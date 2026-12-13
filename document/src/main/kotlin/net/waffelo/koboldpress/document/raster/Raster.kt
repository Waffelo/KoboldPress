package net.waffelo.koboldpress.document.raster

/** Row-major ARGB pixels; the platform-free image type of the print pipeline. */
class Raster(
    val width: Int,
    val height: Int,
    val argb: IntArray = IntArray(width * height),
) {
    init {
        require(width > 0 && height > 0 && argb.size == width * height) { "bad raster ${width}x$height" }
    }

    operator fun get(
        x: Int,
        y: Int,
    ): Int = argb[y * width + x]

    operator fun set(
        x: Int,
        y: Int,
        color: Int,
    ) {
        argb[y * width + x] = color
    }
}
