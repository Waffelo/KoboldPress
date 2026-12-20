package net.waffelo.koboldpress.document.poster

import net.waffelo.koboldpress.document.PageSize
import net.waffelo.koboldpress.document.editor.Document
import net.waffelo.koboldpress.document.editor.ImageLayer
import net.waffelo.koboldpress.document.editor.Transform
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Where a photo sits on the poster. [fill] covers the poster, otherwise the photo fits inside it.
 * [zoom] is at least 1. [panX] and [panY] move the photo's centre away from the poster's centre, in millimetres.
 */
data class PosterPlacement(
    val imageWidth: Int,
    val imageHeight: Int,
    val fill: Boolean = true,
    val zoom: Float = 1f,
    val panX: Float = 0f,
    val panY: Float = 0f,
) {
    /** The photo on the poster canvas, in millimetres. The pan is clamped so a filled poster has no gap. */
    fun transform(grid: PosterGrid): Transform {
        val posterW = grid.columns * PageSize.WIDTH_MM.toFloat()
        val posterH = grid.rows * PageSize.HEIGHT_MM.toFloat()
        val base =
            if (fill) {
                max(posterW / imageWidth, posterH / imageHeight)
            } else {
                min(posterW / imageWidth, posterH / imageHeight)
            }
        val scale = base * max(zoom, 1f)
        val width = imageWidth * scale
        val height = imageHeight * scale
        val reachX = abs(width - posterW) / 2
        val reachY = abs(height - posterH) / 2
        return Transform(
            cx = posterW / 2 + panX.coerceIn(-reachX, reachX),
            cy = posterH / 2 + panY.coerceIn(-reachY, reachY),
            width = width,
            height = height,
        )
    }

    /** The sheet for [tile]: the same photo, shifted by the pages before it. */
    fun tileDocument(
        grid: PosterGrid,
        tile: PosterTile,
        source: String,
    ): Document {
        val whole = transform(grid)
        val moved =
            whole.copy(
                cx = whole.cx - tile.x / PosterGrid.PAGE_WIDTH * PageSize.WIDTH_MM.toFloat(),
                cy = whole.cy - tile.y / PosterGrid.PAGE_HEIGHT * PageSize.HEIGHT_MM.toFloat(),
            )
        return Document(layers = listOf(ImageLayer(1, source, imageWidth, imageHeight, moved)))
    }
}
