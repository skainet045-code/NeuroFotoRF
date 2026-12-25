package com.neurofotorf.image

/** CIE Lab luminance/chroma conversion shared by colorization models. */
object LabColorization {
    data class Luminance(val width: Int, val height: Int, val values: FloatArray)

    fun extractLuminance(argb: IntArray, width: Int, height: Int): Luminance {
        require(width > 0 && height > 0 && width.toLong() * height == argb.size.toLong()) {
            "Pixel dimensions do not match the input"
        }
        return Luminance(width, height, FloatArray(argb.size) { luminance(argb[it]) })
    }

    /** Creates the neutral-gray RGB input expected by DDColor from source L*. */
    fun neutralGrayPixels(argb: IntArray, width: Int, height: Int): IntArray {
        val l = extractLuminance(argb, width, height)
        return IntArray(argb.size) { index ->
            val fy = (l.values[index].toDouble() + 16.0) / 116.0
            val channel = (linearToSrgb(labInverse(fy)) * 255.0).toInt().coerceIn(0, 255)
            (0xff shl 24) or (channel shl 16) or (channel shl 8) or channel
        }
    }

    /** Combines source L-star with predicted a-star and b-star channels of identical dimensions. */
    fun applyChroma(luminance: Luminance, a: FloatArray, b: FloatArray): IntArray {
        val count = luminance.width.toLong() * luminance.height
        require(count == luminance.values.size.toLong() && count == a.size.toLong() && count == b.size.toLong()) {
            "Lab channel dimensions do not match"
        }
        return IntArray(luminance.values.size) { index ->
            labToArgb(luminance.values[index], a[index], b[index])
        }
    }

    /** Colorizes one source row while sampling the lower-resolution DDColor a/b planes bilinearly. */
    fun colorizeRow(
        sourceRow: IntArray,
        rowIndex: Int,
        imageWidth: Int,
        imageHeight: Int,
        a: FloatArray,
        b: FloatArray,
        chromaWidth: Int,
        chromaHeight: Int
    ): IntArray {
        require(imageWidth > 0 && imageHeight > 0 && rowIndex in 0 until imageHeight)
        require(sourceRow.size == imageWidth)
        val chromaCount = chromaWidth.toLong() * chromaHeight
        require(chromaWidth > 0 && chromaHeight > 0 &&
            chromaCount == a.size.toLong() && chromaCount == b.size.toLong()) {
            "Predicted chroma dimensions do not match"
        }
        return IntArray(imageWidth) { x ->
            val modelX = ((x + 0.5) * chromaWidth / imageWidth - 0.5)
                .coerceIn(0.0, (chromaWidth - 1).toDouble())
            val modelY = ((rowIndex + 0.5) * chromaHeight / imageHeight - 0.5)
                .coerceIn(0.0, (chromaHeight - 1).toDouble())
            val aa = sample(a, chromaWidth, chromaHeight, modelX, modelY)
            val bb = sample(b, chromaWidth, chromaHeight, modelX, modelY)
            labToArgb(luminance(sourceRow[x]), aa, bb)
        }
    }

    private fun sample(values: FloatArray, width: Int, height: Int, x: Double, y: Double): Float {
        val x0 = x.toInt()
        val y0 = y.toInt()
        val x1 = minOf(x0 + 1, width - 1)
        val y1 = minOf(y0 + 1, height - 1)
        val dx = x - x0
        val dy = y - y0
        fun value(px: Int, py: Int) = values[py * width + px]
            .takeIf { it.isFinite() }?.toDouble() ?: 0.0
        val top = value(x0, y0) * (1.0 - dx) + value(x1, y0) * dx
        val bottom = value(x0, y1) * (1.0 - dx) + value(x1, y1) * dx
        return (top * (1.0 - dy) + bottom * dy).toFloat()
    }

    private fun luminance(pixel: Int): Float {
        val r = srgbToLinear((pixel ushr 16 and 0xff) / 255.0)
        val g = srgbToLinear((pixel ushr 8 and 0xff) / 255.0)
        val b = srgbToLinear((pixel and 0xff) / 255.0)
        val y = 0.2126729 * r + 0.7151522 * g + 0.0721750 * b
        return (116.0 * labF(y / D65_Y) - 16.0).toFloat().coerceIn(0f, 100f)
    }

    private fun labToArgb(lightness: Float, a: Float, b: Float): Int {
        val l = lightness.toDouble().coerceIn(0.0, 100.0)
        val aa = a.takeIf { it.isFinite() }?.toDouble()?.coerceIn(-128.0, 127.0) ?: 0.0
        val bb = b.takeIf { it.isFinite() }?.toDouble()?.coerceIn(-128.0, 127.0) ?: 0.0
        val fy = (l + 16.0) / 116.0
        val x = D65_X * labInverse(fy + aa / 500.0)
        val y = D65_Y * labInverse(fy)
        val z = D65_Z * labInverse(fy - bb / 200.0)
        val red = 3.2404542 * x - 1.5371385 * y - 0.4985314 * z
        val green = -0.9692660 * x + 1.8760108 * y + 0.0415560 * z
        val blue = 0.0556434 * x - 0.2040259 * y + 1.0572252 * z
        val ri = (linearToSrgb(red) * 255.0).toInt().coerceIn(0, 255)
        val gi = (linearToSrgb(green) * 255.0).toInt().coerceIn(0, 255)
        val bi = (linearToSrgb(blue) * 255.0).toInt().coerceIn(0, 255)
        return (0xff shl 24) or (ri shl 16) or (gi shl 8) or bi
    }

    private fun srgbToLinear(value: Double): Double =
        if (value <= 0.04045) value / 12.92 else Math.pow((value + 0.055) / 1.055, 2.4)

    private fun linearToSrgb(value: Double): Double {
        val v = value.coerceIn(0.0, 1.0)
        return if (v <= 0.0031308) 12.92 * v
        else 1.055 * Math.pow(v, 1.0 / 2.4) - 0.055
    }

    private fun labF(value: Double): Double {
        val delta = 6.0 / 29.0
        return if (value > delta * delta * delta) Math.cbrt(value)
        else value / (3.0 * delta * delta) + 4.0 / 29.0
    }

    private fun labInverse(value: Double): Double {
        val delta = 6.0 / 29.0
        return if (value > delta) value * value * value
        else 3.0 * delta * delta * (value - 4.0 / 29.0)
    }

    private const val D65_X = 0.95047
    private const val D65_Y = 1.0
    private const val D65_Z = 1.08883
}
