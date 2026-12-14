package net.waffelo.koboldpress.document.editor

import kotlinx.serialization.Serializable

private const val MIDDLE = 128f
private const val BRIGHTNESS_RANGE = 128f
private const val RED = 0.213f
private const val GREEN = 0.715f
private const val BLUE = 0.072f
private const val COLUMNS = 5
private const val CHANNELS = 3

/** Each value runs from -1 to 1; 0 leaves the photo alone. */
@Serializable
data class Adjustments(
    val brightness: Float = 0f,
    val contrast: Float = 0f,
    val saturation: Float = 0f,
) {
    /** A 4x5 color matrix (RGBA rows, offsets in 0..255): saturation, then contrast, then brightness. */
    fun colorMatrix(): FloatArray {
        val s = 1f + saturation
        val c = 1f + contrast
        val offset = MIDDLE * (1f - c) + brightness * BRIGHTNESS_RANGE
        val weights = floatArrayOf(RED, GREEN, BLUE)
        val matrix = FloatArray(COLUMNS * (CHANNELS + 1))
        for (row in 0 until CHANNELS) {
            for (column in 0 until CHANNELS) {
                val own = if (row == column) s else 0f
                matrix[row * COLUMNS + column] = c * (weights[column] * (1f - s) + own)
            }
            matrix[row * COLUMNS + COLUMNS - 1] = offset
        }
        matrix[CHANNELS * COLUMNS + CHANNELS] = 1f
        return matrix
    }
}
