package net.waffelo.koboldpress.render

import net.waffelo.koboldpress.document.raster.PrinterRaster

/** Fill crops the photo to cover the sheet; Fit shows all of it on a white background. */
enum class FitMode { Fill, Fit }

/** Where a photo lands on the page: its size after [quarterTurns] clockwise turns, centred. */
data class Placement(
    val quarterTurns: Int,
    val width: Float,
    val height: Float,
)

/** Landscape photos get one extra turn so that they suit the portrait sheet. */
fun placement(
    srcWidth: Int,
    srcHeight: Int,
    mode: FitMode,
    quarterTurns: Int,
): Placement {
    val turns = (quarterTurns + if (srcWidth > srcHeight) 1 else 0).mod(TURNS)
    val sideways = turns % 2 == 1
    val width = (if (sideways) srcHeight else srcWidth).toFloat()
    val height = (if (sideways) srcWidth else srcHeight).toFloat()
    val horizontal = PrinterRaster.PAGE_WIDTH / width
    val vertical = PrinterRaster.PAGE_HEIGHT / height
    val scale = if (mode == FitMode.Fill) maxOf(horizontal, vertical) else minOf(horizontal, vertical)
    return Placement(turns, width * scale, height * scale)
}

private const val TURNS = 4
