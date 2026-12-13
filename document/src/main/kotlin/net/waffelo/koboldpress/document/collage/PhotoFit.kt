package net.waffelo.koboldpress.document.collage

/** How to draw a photo in a slot: its [scale], and how far its centre may move from the slot's centre. */
data class PhotoFit(
    val scale: Float,
    val maxX: Float,
    val maxY: Float,
)

/** The photo always covers the slot. Sizes are in the caller's units. */
fun fitPhoto(
    photoWidth: Int,
    photoHeight: Int,
    slotWidth: Float,
    slotHeight: Float,
    quarterTurns: Int,
    zoom: Float,
): PhotoFit {
    val sideways = quarterTurns % 2 != 0
    val width = (if (sideways) photoHeight else photoWidth).toFloat()
    val height = (if (sideways) photoWidth else photoHeight).toFloat()
    val scale = maxOf(slotWidth / width, slotHeight / height) * zoom
    return PhotoFit(
        scale,
        maxOf(width * scale - slotWidth, 0f) / 2f,
        maxOf(height * scale - slotHeight, 0f) / 2f,
    )
}
