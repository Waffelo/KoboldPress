package net.waffelo.koboldpress.document.sticker

import net.waffelo.koboldpress.document.PageSize
import kotlin.math.roundToInt

/** A circle on the sheet, in millimetres from its top-left corner. */
data class Circle(
    val cx: Float,
    val cy: Float,
    val radius: Float,
)

/** Canon's pre-cut circle sticker paper: two circles on one 2x3" sheet. */
object StickerSheet {
    const val DIAMETER_MM = 33.5f

    /** Artwork runs this far past the cut line, so a cut that is slightly off leaves no white edge. */
    const val BLEED_MM = 0.5f

    /** The most the saved offset may move the circles. */
    const val MAX_OFFSET_MM = 5f

    private const val STEP = 0.1f

    // shortcut: placeholder centres (even quarters of the sheet). Replace with measured values (docs/calibration.md)
    // before any real sticker print.
    private val centres =
        listOf(
            PageSize.WIDTH_MM.toFloat() / 2 to PageSize.HEIGHT_MM.toFloat() * 0.25f,
            PageSize.WIDTH_MM.toFloat() / 2 to PageSize.HEIGHT_MM.toFloat() * 0.75f,
        )

    /** The two circles, moved by the printer's saved offset. */
    fun circles(
        offsetX: Float = 0f,
        offsetY: Float = 0f,
    ): List<Circle> = centres.map { (x, y) -> Circle(x + offsetX, y + offsetY, DIAMETER_MM / 2) }

    /** [value] moved by [tenths] steps of 0.1 mm, kept within +-[MAX_OFFSET_MM]. */
    fun nudge(
        value: Float,
        tenths: Int,
    ): Float =
        (((value / STEP).roundToInt() + tenths) * STEP)
            .coerceIn(-MAX_OFFSET_MM, MAX_OFFSET_MM)
            .let { (it / STEP).roundToInt() * STEP }
}

/** Where along the rim the text runs. */
enum class Arc { Top, Bottom }

/**
 * What is on one circle. [panX] and [panY] run from -1 to 1 across the part of the photo that is cut off.
 * [light] text is white with a dark outline, otherwise black with a light one.
 */
data class Face<P>(
    val photo: P? = null,
    val quarterTurns: Int = 0,
    val zoom: Float = 1f,
    val panX: Float = 0f,
    val panY: Float = 0f,
    val text: String = "",
    val arc: Arc = Arc.Top,
    val light: Boolean = true,
)

/** Two circles of artwork. Immutable: every edit returns a new one. */
data class Sticker<P>(
    val faces: List<Face<P>> = List(2) { Face() },
) {
    val isEmpty: Boolean get() = faces.all { it.photo == null && it.text.isBlank() }

    fun withFace(
        index: Int,
        change: (Face<P>) -> Face<P>,
    ): Sticker<P> = copy(faces = faces.mapIndexed { i, face -> if (i == index) change(face) else face })

    /** Puts face [index] on both circles. */
    fun copyToOther(index: Int): Sticker<P> = copy(faces = List(faces.size) { faces[index] })
}
