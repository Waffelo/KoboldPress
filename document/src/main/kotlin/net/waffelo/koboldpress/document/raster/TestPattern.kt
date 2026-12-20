package net.waffelo.koboldpress.document.raster

/**
 * A page for checking the printer by eye: a frame at the very edge, a gray ramp, three colour bars and a
 * centred cross. Drawn at the page size ([PrinterRaster.PAGE_WIDTH] × [PrinterRaster.PAGE_HEIGHT]).
 */
object TestPattern {
    const val FRAME = 8
    const val RAMP_STEPS = 10
    const val RAMP_TOP = 200
    private const val RAMP_HEIGHT = 300
    private const val BAR_TOP = 700
    private const val BAR_HEIGHT = 300
    private const val CROSS_HALF = 120
    private const val CROSS_THICK = 6
    private const val BLACK = 0xFF000000.toInt()
    private const val WHITE = -1
    private val BARS = intArrayOf(0xFFFF0000.toInt(), 0xFF00FF00.toInt(), 0xFF0000FF.toInt())
    private const val GRAY_MAX = 255
    private const val OPAQUE = 0xFF000000.toInt()
    private const val GRAY_UNIT = 0x010101

    fun page(): Raster {
        val w = PrinterRaster.PAGE_WIDTH
        val h = PrinterRaster.PAGE_HEIGHT
        val page = Raster(w, h, IntArray(w * h) { WHITE })
        fill(page, 0, 0, w, FRAME, BLACK)
        fill(page, 0, h - FRAME, w, FRAME, BLACK)
        fill(page, 0, 0, FRAME, h, BLACK)
        fill(page, w - FRAME, 0, FRAME, h, BLACK)
        val step = w / RAMP_STEPS
        for (i in 0 until RAMP_STEPS) {
            val gray = GRAY_MAX - GRAY_MAX * i / (RAMP_STEPS - 1)
            fill(page, i * step, RAMP_TOP, step, RAMP_HEIGHT, OPAQUE or (gray * GRAY_UNIT))
        }
        val bar = w / BARS.size
        BARS.forEachIndexed { i, color -> fill(page, i * bar, BAR_TOP, bar, BAR_HEIGHT, color) }
        fill(page, w / 2 - CROSS_HALF, h / 2 - CROSS_THICK / 2, 2 * CROSS_HALF, CROSS_THICK, BLACK)
        fill(page, w / 2 - CROSS_THICK / 2, h / 2 - CROSS_HALF, CROSS_THICK, 2 * CROSS_HALF, BLACK)
        return page
    }

    private fun fill(
        page: Raster,
        left: Int,
        top: Int,
        width: Int,
        height: Int,
        color: Int,
    ) {
        for (y in top until top + height) {
            for (x in left until left + width) page[x, y] = color
        }
    }
}
