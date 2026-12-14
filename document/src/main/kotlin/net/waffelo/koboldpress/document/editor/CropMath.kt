package net.waffelo.koboldpress.document.editor

/** The smallest crop, as a fraction of the photo. */
private const val MIN_CROP = 0.05f
private const val HALF = 0.5f
private const val TURNS = 4
private const val CLOCKWISE = 1
private const val UPSIDE_DOWN = 2
private const val COUNTERCLOCKWISE = 3

internal fun ImageLayer.cropped(next: Crop): ImageLayer {
    val t = transform
    val scaleX = t.width / (crop.right - crop.left)
    val scaleY = t.height / (crop.bottom - crop.top)
    val dx = ((next.left + next.right) - (crop.left + crop.right)) * HALF * scaleX
    val dy = ((next.top + next.bottom) - (crop.top + crop.bottom)) * HALF * scaleY
    val shift = turn(if (t.flipH) -dx else dx, if (t.flipV) -dy else dy, t.rotation)
    return copy(
        crop = next,
        transform =
            t.copy(
                cx = t.cx + shift.x,
                cy = t.cy + shift.y,
                width = (next.right - next.left) * scaleX,
                height = (next.bottom - next.top) * scaleY,
            ),
    )
}

/** The crop as seen after the layer's flips and then [turns] clockwise quarter turns. */
fun Crop.oriented(
    turns: Int,
    flipH: Boolean,
    flipV: Boolean,
): Crop = flipped(flipH, flipV).turned(turns)

/** Back from what is seen to the photo's own axes. */
fun Crop.unoriented(
    turns: Int,
    flipH: Boolean,
    flipV: Boolean,
): Crop = turned(-turns).flipped(flipH, flipV)

private fun Crop.flipped(
    horizontal: Boolean,
    vertical: Boolean,
): Crop =
    Crop(
        if (horizontal) 1 - right else left,
        if (vertical) 1 - bottom else top,
        if (horizontal) 1 - left else right,
        if (vertical) 1 - top else bottom,
    )

private fun Crop.turned(turns: Int): Crop =
    when (turns.mod(TURNS)) {
        CLOCKWISE -> Crop(1 - bottom, left, 1 - top, right)
        UPSIDE_DOWN -> Crop(1 - right, 1 - bottom, 1 - left, 1 - top)
        COUNTERCLOCKWISE -> Crop(top, 1 - right, bottom, 1 - left)
        else -> this
    }

/** The largest centred crop of a [width]x[height] photo whose pixels are [ratio] (width over height). */
fun aspectCrop(
    width: Int,
    height: Int,
    ratio: Float,
): Crop {
    val own = width.toFloat() / height
    val cropWidth = minOf(1f, ratio / own)
    val cropHeight = minOf(1f, own / ratio)
    return Crop((1 - cropWidth) / 2, (1 - cropHeight) / 2, (1 + cropWidth) / 2, (1 + cropHeight) / 2)
}

/**
 * Drags [corner] to the fractions [u], [v] of the photo. [ratio] fixes crop height over crop width, in
 * fractions; null leaves both free.
 */
fun Crop.drag(
    corner: Corner,
    u: Float,
    v: Float,
    ratio: Float?,
): Crop {
    val anchorX = if (corner.sx > 0) left else right
    val anchorY = if (corner.sy > 0) top else bottom
    val roomX = if (corner.sx > 0) 1 - anchorX else anchorX
    val roomY = if (corner.sy > 0) 1 - anchorY else anchorY
    var width = ((u - anchorX) * corner.sx).coerceIn(minOf(MIN_CROP, roomX), roomX)
    var height = ((v - anchorY) * corner.sy).coerceIn(minOf(MIN_CROP, roomY), roomY)
    if (ratio != null) {
        width = minOf(width, roomY / ratio)
        height = width * ratio
    }
    val x = anchorX + corner.sx * width
    val y = anchorY + corner.sy * height
    return Crop(minOf(anchorX, x), minOf(anchorY, y), maxOf(anchorX, x), maxOf(anchorY, y))
}

/** Slides the crop without resizing it, staying on the photo. */
fun Crop.moved(
    du: Float,
    dv: Float,
): Crop {
    val x = du.coerceIn(-left, 1 - right)
    val y = dv.coerceIn(-top, 1 - bottom)
    return Crop(left + x, top + y, right + x, bottom + y)
}
