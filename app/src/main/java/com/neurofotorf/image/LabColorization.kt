package com.neurofotorf.image

/** Model-independent CIE Lab postprocessing for photo colorization. */
object LabColorization {
    data class Luminance(val width: Int, val height: Int, val values: FloatArray)

    fun extractLuminance(argb: IntArray, width: Int, height: Int): Luminance {
        require(width > 0 && height > 0 && width.toLong() * height == argb.size.toLong()) {
            "Pixel dimensions do not match the input"
        }
        val lightness = FloatArray(argb.size)
        for (i in argb.indices) {
            val pixel = argb[i]
            val r = srgbToLinear((pixel ushr 16 and 0xff) / 255.0)
            val g = srgbToLinear((pixel ushr 8 and 0xff) / 255.0)
            val b = srgbToLinear((pixel and 0xff) / 255.0)
            val y = 0.2126729 * r + 0.7151522 * g + 0.0721750 * b
            lightness[i] = (116.0 * labF(y / D65_Y) - 16.0).toFloat().coerceIn(0f, 100f)
        }
        return Luminance(width, height, lightness)
    }

    /** Combines source L-star with predicted a-star and b-star channels, all row-major. */
    fun applyChroma(luminance: Luminance, a: FloatArray, b: FloatArray): IntArray {
        val count = luminance.width.toLong() * luminance.height
        require(count == luminance.values.size.toLong() && count == a.size.toLong() && count == b.size.toLong()) {
            "Lab channel dimensions do not match"
        }
        return IntArray(luminance.values.size) { index ->
            val l = luminance.values[index].toDouble().coerceIn(0.0, 100.0)
            val aa = a[index].takeIf { it.isFinite() }?.toDouble()?.coerceIn(-128.0, 127.0) ?: 0.0
            val bb = b[index].takeIf { it.isFinite() }?.toDouble()?.coerceIn(-128.0, 127.0) ?: 0.0
            val fy = (l + 16.0) / 116.0
            val y = D65_Y * labInverse(fy)
            if (aa == 0.0 && bb == 0.0) {
                // Keep the neutral axis exactly neutral; rounded XYZ/RGB matrices can
                // otherwise introduce a one-level channel tint in grayscale pixels.
                val gray = (linearToSrgb(y) * 255.0).toInt().coerceIn(0, 255)
                (0xff shl 24) or (gray shl 16) or (gray shl 8) or gray
            } else {
                val x = D65_X * labInverse(fy + aa / 500.0)
                val z = D65_Z * labInverse(fy - bb / 200.0)
                val red = 3.2404542 * x - 1.5371385 * y - 0.4985314 * z
                val green = -0.9692660 * x + 1.8760108 * y + 0.0415560 * z
                val blue = 0.0556434 * x - 0.2040259 * y + 1.0572252 * z
                val ri = (linearToSrgb(red) * 255.0).toInt().coerceIn(0, 255)
                val gi = (linearToSrgb(green) * 255.0).toInt().coerceIn(0, 255)
                val bi = (linearToSrgb(blue) * 255.0).toInt().coerceIn(0, 255)
                (0xff shl 24) or (ri shl 16) or (gi shl 8) or bi
            }
        }
    }

    private fun srgbToLinear(value: Double): Double =
        if (value <= 0.04045) value / 12.92 else Math.pow((value + 0.055) / 1.055, 2.4)

    private fun linearToSrgb(value: Double): Double {
        val v = value.coerceIn(0.0, 1.0)
        return if (v <= 0.0031308) 12.92 * v
        else 1.055 * Math.pow((v + 0.055) / 1.055, 2.4) - 0.055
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
