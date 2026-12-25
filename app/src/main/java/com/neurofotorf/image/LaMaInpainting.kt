package com.neurofotorf.image

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt

/**
 * Runs fixed-size LaMa inferences over overlapping source-space tiles.
 *
 * Tile outputs are spooled to a temporary file. The final pass blends them
 * one source row at a time, keeping RAM independent of the number of tiles.
 */
object LaMaInpainting {
    const val INPUT_SIZE = 512
    const val DEFAULT_OVERLAP = 64
    private const val MAX_TILE_WEIGHT = 63
    private const val BYTES_PER_PIXEL = 4

    fun process(
        source: Bitmap,
        mask: Bitmap,
        session: OrtSession,
        copySource: Boolean = true,
        scratchDirectory: File? = null
    ): Bitmap {
        require(source.width == mask.width && source.height == mask.height) {
            "Damage mask dimensions must match the source photo"
        }
        val width = source.width
        val height = source.height
        val bounds = findMaskBounds(mask)
            ?: throw IllegalArgumentException("Нарисуйте кистью область для восстановления")
        // Keep real image context around the painted area; tiling only the
        // mask bounds would leave LaMa without neighboring structure.
        val processingRegion = InpaintingGeometry.contextCrop(
            bounds, width, height, contextScale = 1.5f
        )
        val tiles = InpaintingGeometry.overlappingTiles(
            processingRegion, width, height, INPUT_SIZE, DEFAULT_OVERLAP
        )
        val tileByteCount = INPUT_SIZE.toLong() * INPUT_SIZE * BYTES_PER_PIXEL
        val totalScratchBytes = Math.multiplyExact(tileByteCount, tiles.size.toLong())
        val directory = scratchDirectory ?: File(System.getProperty("java.io.tmpdir") ?: ".")
        check(directory.exists() || directory.mkdirs()) { "Не удалось создать временную папку LaMa" }
        check(directory.usableSpace >= totalScratchBytes + tileByteCount) {
            "Недостаточно свободного места для временных тайлов LaMa"
        }
        val scratch = File.createTempFile("lama-tiles-", ".bin", directory)

        try {
            RandomAccessFile(scratch, "rw").use { tileStore ->
                tileStore.setLength(totalScratchBytes)
                tiles.forEachIndexed { index, tile ->
                    val generated = inferTile(source, mask, tile, session)
                    try {
                        val bytes = ByteBuffer.allocate(INPUT_SIZE * INPUT_SIZE * BYTES_PER_PIXEL)
                            .order(ByteOrder.BIG_ENDIAN)
                        for (pixel in generated) bytes.putInt(pixel)
                        tileStore.seek(index * tileByteCount)
                        tileStore.write(bytes.array())
                    } finally {
                        generated.fill(Color.TRANSPARENT)
                    }
                }

                val output = if (copySource) {
                    source.copy(Bitmap.Config.ARGB_8888, true)
                        ?: error("Не удалось создать bitmap результата LaMa")
                } else {
                    source
                }
                try {
                    compositeRows(
                        source, mask, output, bounds, processingRegion, tiles, tileStore, tileByteCount
                    )
                    return output
                } catch (error: Throwable) {
                    if (output !== source) output.recycle()
                    throw error
                }
            }
        } finally {
            scratch.delete()
        }
    }

    private fun inferTile(
        source: Bitmap,
        mask: Bitmap,
        tile: IntRect,
        session: OrtSession
    ): IntArray {
        val inputImage = Bitmap.createBitmap(INPUT_SIZE, INPUT_SIZE, Bitmap.Config.ARGB_8888)
        val inputMask = Bitmap.createBitmap(INPUT_SIZE, INPUT_SIZE, Bitmap.Config.ARGB_8888)
        try {
            val sourceRect = Rect(tile.left, tile.top, tile.right, tile.bottom)
            val targetRect = RectF(0f, 0f, INPUT_SIZE.toFloat(), INPUT_SIZE.toFloat())
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            Canvas(inputImage).drawBitmap(source, sourceRect, targetRect, paint)
            Canvas(inputMask).drawBitmap(mask, sourceRect, targetRect, paint)

            val imagePixels = IntArray(INPUT_SIZE * INPUT_SIZE)
            val maskPixels = IntArray(INPUT_SIZE * INPUT_SIZE)
            inputImage.getPixels(imagePixels, 0, INPUT_SIZE, 0, 0, INPUT_SIZE, INPUT_SIZE)
            inputMask.getPixels(maskPixels, 0, INPUT_SIZE, 0, 0, INPUT_SIZE, INPUT_SIZE)
            val imageBuffer = LaMaTensorEncoder.imageNchw(imagePixels, INPUT_SIZE, INPUT_SIZE)
            val maskAlpha = IntArray(maskPixels.size) { Color.alpha(maskPixels[it]) }
            val maskBuffer = LaMaTensorEncoder.maskNchw(maskAlpha, INPUT_SIZE, INPUT_SIZE)
            LaMaInputTensorValidator.validateImageNchw(
                imageBuffer, longArrayOf(1, 3, INPUT_SIZE.toLong(), INPUT_SIZE.toLong()),
                INPUT_SIZE, INPUT_SIZE
            )
            LaMaInputTensorValidator.validateMaskNchw(
                maskBuffer, longArrayOf(1, 1, INPUT_SIZE.toLong(), INPUT_SIZE.toLong()),
                INPUT_SIZE, INPUT_SIZE
            )
            val plane = INPUT_SIZE * INPUT_SIZE

            return OnnxTensor.createTensor(
                OrtEnvironment.getEnvironment(), imageBuffer,
                longArrayOf(1, 3, INPUT_SIZE.toLong(), INPUT_SIZE.toLong())
            ).use { imageTensor ->
                OnnxTensor.createTensor(
                    OrtEnvironment.getEnvironment(), maskBuffer,
                    longArrayOf(1, 1, INPUT_SIZE.toLong(), INPUT_SIZE.toLong())
                ).use { maskTensor ->
                    session.run(mapOf("image" to imageTensor, "mask" to maskTensor)).use { result ->
                        val tensor = result.get("output").orElseThrow {
                            IllegalStateException("LaMa did not return output")
                        } as? OnnxTensor ?: error("LaMa output is not a tensor")
                        check(tensor.info.type == ai.onnxruntime.OnnxJavaType.FLOAT) {
                            "LaMa output is not float32"
                        }
                        LaMaOutputDecoder.decodeRgbNchw(
                            tensor.floatBuffer ?: error("LaMa output has no float buffer"),
                            tensor.info.shape,
                            INPUT_SIZE,
                            INPUT_SIZE
                        )
                    }
                }
            }
        } finally {
            inputImage.recycle()
            inputMask.recycle()
        }
    }

    private fun compositeRows(
        source: Bitmap,
        mask: Bitmap,
        output: Bitmap,
        bounds: IntRect,
        processingRegion: IntRect,
        tiles: List<IntRect>,
        store: RandomAccessFile,
        tileByteCount: Long
    ) {
        val rowWidth = bounds.width
        val sourceRow = IntArray(rowWidth)
        val maskRow = IntArray(rowWidth)
        val outputRow = IntArray(rowWidth)
        val redSums = IntArray(rowWidth)
        val greenSums = IntArray(rowWidth)
        val blueSums = IntArray(rowWidth)
        val weightSums = IntArray(rowWidth)
        val rowBytes0 = ByteArray(INPUT_SIZE * BYTES_PER_PIXEL)
        val rowBytes1 = ByteArray(INPUT_SIZE * BYTES_PER_PIXEL)
        val tileRow0 = IntArray(INPUT_SIZE)
        val tileRow1 = IntArray(INPUT_SIZE)

        for (y in bounds.top until bounds.bottom) {
            redSums.fill(0)
            greenSums.fill(0)
            blueSums.fill(0)
            weightSums.fill(0)

            tiles.forEachIndexed { tileIndex, tile ->
                if (y < tile.top || y >= tile.bottom) return@forEachIndexed
                val modelY = ((y - tile.top + 0.5f) * INPUT_SIZE / tile.height - 0.5f)
                    .coerceIn(0f, (INPUT_SIZE - 1).toFloat())
                val y0 = modelY.toInt()
                val y1 = minOf(y0 + 1, INPUT_SIZE - 1)
                val dy = modelY - y0
                val tileOffset = tileIndex * tileByteCount
                readTileRow(store, tileOffset + y0.toLong() * INPUT_SIZE * BYTES_PER_PIXEL, rowBytes0, tileRow0)
                if (y1 == y0) {
                    tileRow1.indices.forEach { tileRow1[it] = tileRow0[it] }
                } else {
                    readTileRow(store, tileOffset + y1.toLong() * INPUT_SIZE * BYTES_PER_PIXEL, rowBytes1, tileRow1)
                }

                val left = maxOf(tile.left, bounds.left)
                val right = minOf(tile.right, bounds.right)
                for (sourceX in left until right) {
                    val localX = sourceX - tile.left
                    val modelX = ((localX + 0.5f) * INPUT_SIZE / tile.width - 0.5f)
                        .coerceIn(0f, (INPUT_SIZE - 1).toFloat())
                    val generated = sampleBilinearRows(tileRow0, tileRow1, modelX, dy)
                    val xWeight = axisWeight(
                        sourceX, tile.left, tile.right, processingRegion.left, processingRegion.right
                    )
                    val yWeight = axisWeight(
                        y, tile.top, tile.bottom, processingRegion.top, processingRegion.bottom
                    )
                    val weight = maxOf(1, (xWeight * yWeight + MAX_TILE_WEIGHT / 2) / MAX_TILE_WEIGHT)
                    val index = sourceX - bounds.left
                    redSums[index] += Color.red(generated) * weight
                    greenSums[index] += Color.green(generated) * weight
                    blueSums[index] += Color.blue(generated) * weight
                    weightSums[index] += weight
                }
            }

            source.getPixels(sourceRow, 0, rowWidth, bounds.left, y, rowWidth, 1)
            mask.getPixels(maskRow, 0, rowWidth, bounds.left, y, rowWidth, 1)
            for (x in 0 until rowWidth) {
                val alpha = Color.alpha(maskRow[x]) / 255f
                val totalWeight = weightSums[x]
                if (alpha <= 0f || totalWeight == 0) {
                    outputRow[x] = sourceRow[x]
                    continue
                }
                val original = sourceRow[x]
                outputRow[x] = Color.rgb(
                    mix(Color.red(original), redSums[x] / totalWeight, alpha),
                    mix(Color.green(original), greenSums[x] / totalWeight, alpha),
                    mix(Color.blue(original), blueSums[x] / totalWeight, alpha)
                )
            }
            output.setPixels(outputRow, 0, rowWidth, bounds.left, y, rowWidth, 1)
        }
    }

    private fun readTileRow(
        store: RandomAccessFile,
        offset: Long,
        bytes: ByteArray,
        pixels: IntArray
    ) {
        store.seek(offset)
        store.readFully(bytes)
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
        for (index in pixels.indices) pixels[index] = buffer.int
    }

    private fun sampleBilinearRows(top: IntArray, bottom: IntArray, x: Float, y: Float): Int {
        val x0 = x.toInt()
        val x1 = minOf(x0 + 1, INPUT_SIZE - 1)
        val dx = x - x0
        fun channel(shift: Int): Int {
            val topValue = ((top[x0] ushr shift) and 0xFF) * (1f - dx) +
                ((top[x1] ushr shift) and 0xFF) * dx
            val bottomValue = ((bottom[x0] ushr shift) and 0xFF) * (1f - dx) +
                ((bottom[x1] ushr shift) and 0xFF) * dx
            return (topValue * (1f - y) + bottomValue * y).roundToInt().coerceIn(0, 255)
        }
        return Color.rgb(channel(16), channel(8), channel(0))
    }

    internal fun axisWeight(
        coordinate: Int,
        tileStart: Int,
        tileEnd: Int,
        regionStart: Int,
        regionEnd: Int
    ): Int {
        var weight = MAX_TILE_WEIGHT
        if (tileStart > regionStart) {
            weight = minOf(weight, ((coordinate - tileStart + 1) * MAX_TILE_WEIGHT / DEFAULT_OVERLAP)
                .coerceIn(1, MAX_TILE_WEIGHT))
        }
        if (tileEnd < regionEnd) {
            weight = minOf(weight, ((tileEnd - coordinate) * MAX_TILE_WEIGHT / DEFAULT_OVERLAP)
                .coerceIn(1, MAX_TILE_WEIGHT))
        }
        return weight
    }

    private fun findMaskBounds(mask: Bitmap): IntRect? {
        val row = IntArray(mask.width)
        var minX = mask.width
        var minY = mask.height
        var maxX = -1
        var maxY = -1
        for (y in 0 until mask.height) {
            mask.getPixels(row, 0, mask.width, 0, y, mask.width, 1)
            for (x in row.indices) {
                if (Color.alpha(row[x]) > 0) {
                    minX = minOf(minX, x)
                    minY = minOf(minY, y)
                    maxX = maxOf(maxX, x)
                    maxY = maxOf(maxY, y)
                }
            }
        }
        return if (maxX < 0) null else IntRect(minX, minY, maxX + 1, maxY + 1)
    }

    private fun safeChannel(value: Float): Int =
        if (value.isFinite()) value.roundToInt().coerceIn(0, 255) else 0

    private fun mix(original: Int, generated: Int, alpha: Float): Int =
        (original * (1f - alpha) + generated * alpha).roundToInt().coerceIn(0, 255)
}
