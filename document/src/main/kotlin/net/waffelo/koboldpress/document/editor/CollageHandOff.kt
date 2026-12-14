package net.waffelo.koboldpress.document.editor

import net.waffelo.koboldpress.document.collage.Cell
import net.waffelo.koboldpress.document.collage.Collage
import net.waffelo.koboldpress.document.collage.Slot
import net.waffelo.koboldpress.document.collage.fitPhoto

private const val QUARTER = 90f
private const val TURNS = 4

/** The collage's photos as free layers that look as they did in their slots. */
fun <P> Collage<P>.toDocument(photoOf: (P) -> Photo): Document =
    Document(
        layers =
            slots
                .zip(shown)
                .mapNotNull { (slot, cell) -> cell.photo?.let { Triple(slot, cell, photoOf(it)) } }
                .mapIndexed { index, (slot, cell, photo) -> layer(index + 1, slot, cell, photo) },
    )

private fun <P> layer(
    id: Int,
    slot: Slot,
    cell: Cell<P>,
    photo: Photo,
): ImageLayer {
    val turns = cell.quarterTurns.mod(TURNS)
    val sideways = turns % 2 == 1
    val fit = fitPhoto(photo.width, photo.height, slot.width, slot.height, turns, cell.zoom)
    // The slot's centre seen from the photo's centre, turned back into the photo's own axes.
    val x = -cell.panX * fit.maxX
    val y = -cell.panY * fit.maxY
    val local =
        when (turns) {
            1 -> Point(y, -x)
            2 -> Point(-x, -y)
            3 -> Point(-y, x)
            else -> Point(x, y)
        }
    val width = if (sideways) slot.height else slot.width
    val height = if (sideways) slot.width else slot.height
    val u = 0.5f + local.x / (photo.width * fit.scale)
    val v = 0.5f + local.y / (photo.height * fit.scale)
    val halfU = width / (photo.width * fit.scale) / 2
    val halfV = height / (photo.height * fit.scale) / 2
    return ImageLayer(
        id = id,
        source = photo.source,
        sourceWidth = photo.width,
        sourceHeight = photo.height,
        transform =
            Transform(slot.x + slot.width / 2, slot.y + slot.height / 2, width, height, rotation = turns * QUARTER),
        crop = Crop(u - halfU, v - halfV, u + halfU, v + halfV),
    )
}
