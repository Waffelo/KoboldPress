// The literals are the codec and colour formulas themselves.
@file:Suppress("MagicNumber")

package net.waffelo.koboldpress.document.jpeg

import net.waffelo.koboldpress.document.raster.Raster
import java.io.ByteArrayOutputStream
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Baseline JPEG (SOF0, JFIF, 4:4:4, no Exif or ICC). Android's `Bitmap.compress` always subsamples chroma to
 * 4:2:0, which the printer pipeline must not do. Alpha is ignored. Tables are those of ITU T.81 annex K.
 */
object JpegEncoder {
    fun encode(
        raster: Raster,
        quality: Int = 90,
    ): ByteArray {
        require(quality in 1..100) { "quality must be 1..100" }
        require(raster.width <= MAX_SIDE && raster.height <= MAX_SIDE) { "image too large" }
        val luma = scaled(LUMA_QUANT, quality)
        val chroma = scaled(CHROMA_QUANT, quality)
        val out = ByteArrayOutputStream(raster.width * raster.height / 4)
        writeHeaders(out, raster, luma, chroma)
        writeScan(out, raster, luma, chroma)
        out.write(0xFF)
        out.write(0xD9)
        return out.toByteArray()
    }

    /** libjpeg's quality scaling. */
    private fun scaled(
        table: IntArray,
        quality: Int,
    ): IntArray {
        val scale = if (quality < 50) 5000 / quality else 200 - quality * 2
        return IntArray(table.size) { ((table[it] * scale + 50) / 100).coerceIn(1, 255) }
    }

    private fun writeHeaders(
        out: ByteArrayOutputStream,
        raster: Raster,
        luma: IntArray,
        chroma: IntArray,
    ) {
        out.write(0xFF)
        out.write(0xD8)
        // JFIF 1.01, no density unit, 1:1 aspect, no thumbnail.
        segment(out, 0xE0, "JFIF".map { it.code }.toIntArray() + intArrayOf(0, 1, 1, 0, 0, 1, 0, 1, 0, 0))
        segment(out, 0xDB, intArrayOf(0) + IntArray(64) { luma[ZIGZAG[it]] })
        segment(out, 0xDB, intArrayOf(1) + IntArray(64) { chroma[ZIGZAG[it]] })
        val h = raster.height
        val w = raster.width
        segment(
            out,
            0xC0,
            intArrayOf(8, h shr 8, h and 0xFF, w shr 8, w and 0xFF, 3, 1, 0x11, 0, 2, 0x11, 1, 3, 0x11, 1),
        )
        segment(out, 0xC4, intArrayOf(0x00) + DC_LUMA_BITS + DC_VALUES)
        segment(out, 0xC4, intArrayOf(0x10) + AC_LUMA_BITS + AC_LUMA_VALUES)
        segment(out, 0xC4, intArrayOf(0x01) + DC_CHROMA_BITS + DC_VALUES)
        segment(out, 0xC4, intArrayOf(0x11) + AC_CHROMA_BITS + AC_CHROMA_VALUES)
        segment(out, 0xDA, intArrayOf(3, 1, 0x00, 2, 0x11, 3, 0x11, 0, 63, 0))
    }

    private fun segment(
        out: ByteArrayOutputStream,
        marker: Int,
        body: IntArray,
    ) {
        val length = body.size + 2
        out.write(0xFF)
        out.write(marker)
        out.write(length shr 8)
        out.write(length and 0xFF)
        body.forEach(out::write)
    }

    private fun writeScan(
        out: ByteArrayOutputStream,
        raster: Raster,
        luma: IntArray,
        chroma: IntArray,
    ) {
        val bits = BitWriter(out)
        val components =
            listOf(
                Component(luma, Huffman(DC_LUMA_BITS, DC_VALUES), Huffman(AC_LUMA_BITS, AC_LUMA_VALUES)),
                Component(chroma, Huffman(DC_CHROMA_BITS, DC_VALUES), Huffman(AC_CHROMA_BITS, AC_CHROMA_VALUES)),
                Component(chroma, Huffman(DC_CHROMA_BITS, DC_VALUES), Huffman(AC_CHROMA_BITS, AC_CHROMA_VALUES)),
            )
        val blocks = Array(3) { FloatArray(64) }
        for (top in 0 until raster.height step 8) {
            for (left in 0 until raster.width step 8) {
                loadBlock(raster, left, top, blocks)
                components.forEachIndexed { i, component -> component.write(blocks[i], bits) }
            }
        }
        bits.flush()
    }

    /** One 8x8 block as level-shifted Y, Cb, Cr. Edge pixels repeat past the image border. */
    private fun loadBlock(
        raster: Raster,
        left: Int,
        top: Int,
        blocks: Array<FloatArray>,
    ) {
        for (i in 0 until 64) {
            val argb = raster[minOf(left + i % 8, raster.width - 1), minOf(top + i / 8, raster.height - 1)]
            val r = argb shr 16 and 0xFF
            val g = argb shr 8 and 0xFF
            val b = argb and 0xFF
            blocks[0][i] = 0.299f * r + 0.587f * g + 0.114f * b - 128f
            blocks[1][i] = -0.168736f * r - 0.331264f * g + 0.5f * b
            blocks[2][i] = 0.5f * r - 0.418688f * g - 0.081312f * b
        }
    }

    private class Component(
        private val quant: IntArray,
        private val dc: Huffman,
        private val ac: Huffman,
    ) {
        private var previousDc = 0
        private val rows = FloatArray(64)
        private val coefficients = IntArray(64)

        fun write(
            block: FloatArray,
            bits: BitWriter,
        ) {
            transform(block)
            val difference = coefficients[0] - previousDc
            previousDc = coefficients[0]
            writeValue(bits, dc, 0, difference)
            var zeros = 0
            for (k in 1 until 64) {
                val value = coefficients[ZIGZAG[k]]
                if (value == 0) {
                    zeros++
                    continue
                }
                while (zeros > 15) {
                    bits.write(ac, 0xF0)
                    zeros -= 16
                }
                writeValue(bits, ac, zeros, value)
                zeros = 0
            }
            if (zeros > 0) bits.write(ac, 0x00)
        }

        private fun writeValue(
            bits: BitWriter,
            table: Huffman,
            zeros: Int,
            value: Int,
        ) {
            val size = 32 - Integer.numberOfLeadingZeros(Math.abs(value))
            bits.write(table, zeros shl 4 or size)
            bits.write(if (value < 0) value - 1 else value, size)
        }

        /** Forward DCT (rows, then columns) and quantisation. */
        private fun transform(block: FloatArray) {
            for (y in 0 until 8) {
                for (u in 0 until 8) {
                    var sum = 0f
                    for (x in 0 until 8) sum += block[y * 8 + x] * COSINES[u * 8 + x]
                    rows[y * 8 + u] = sum
                }
            }
            for (v in 0 until 8) {
                for (u in 0 until 8) {
                    var sum = 0f
                    for (y in 0 until 8) sum += rows[y * 8 + u] * COSINES[v * 8 + y]
                    coefficients[v * 8 + u] = (sum / quant[v * 8 + u]).roundToInt()
                }
            }
        }
    }

    /** Canonical Huffman codes built from the code-length counts and symbol list. */
    private class Huffman(
        counts: IntArray,
        values: IntArray,
    ) {
        val codes = IntArray(256)
        val sizes = IntArray(256)

        init {
            var code = 0
            var next = 0
            counts.forEachIndexed { index, count ->
                repeat(count) {
                    codes[values[next]] = code++
                    sizes[values[next]] = index + 1
                    next++
                }
                code = code shl 1
            }
        }
    }

    private class BitWriter(
        private val out: ByteArrayOutputStream,
    ) {
        private var buffer = 0
        private var count = 0

        fun write(
            table: Huffman,
            symbol: Int,
        ) = write(table.codes[symbol], table.sizes[symbol])

        fun write(
            value: Int,
            size: Int,
        ) {
            for (bit in size - 1 downTo 0) {
                buffer = buffer shl 1 or (value shr bit and 1)
                if (++count == 8) {
                    out.write(buffer)
                    if (buffer == 0xFF) out.write(0x00)
                    buffer = 0
                    count = 0
                }
            }
        }

        fun flush() {
            if (count > 0) write((1 shl (8 - count)) - 1, 8 - count)
        }
    }

    private const val MAX_SIDE = 65_535

    /** DCT basis including the normalisation factor, indexed `u * 8 + x`. */
    private val COSINES =
        FloatArray(64) {
            val u = it / 8
            val x = it % 8
            val scale = if (u == 0) sqrt(0.125) else 0.5
            (scale * cos((2 * x + 1) * u * PI / 16)).toFloat()
        }

    private fun hex(text: String) = text.split(' ').map { it.toInt(16) }.toIntArray()

    private val ZIGZAG =
        intArrayOf(
            0,
            1,
            8,
            16,
            9,
            2,
            3,
            10,
            17,
            24,
            32,
            25,
            18,
            11,
            4,
            5,
            12,
            19,
            26,
            33,
            40,
            48,
            41,
            34,
            27,
            20,
            13,
            6,
            7,
            14,
            21,
            28,
            35,
            42,
            49,
            56,
            57,
            50,
            43,
            36,
            29,
            22,
            15,
            23,
            30,
            37,
            44,
            51,
            58,
            59,
            52,
            45,
            38,
            31,
            39,
            46,
            53,
            60,
            61,
            54,
            47,
            55,
            62,
            63,
        )

    private val LUMA_QUANT =
        intArrayOf(
            16,
            11,
            10,
            16,
            24,
            40,
            51,
            61,
            12,
            12,
            14,
            19,
            26,
            58,
            60,
            55,
            14,
            13,
            16,
            24,
            40,
            57,
            69,
            56,
            14,
            17,
            22,
            29,
            51,
            87,
            80,
            62,
            18,
            22,
            37,
            56,
            68,
            109,
            103,
            77,
            24,
            35,
            55,
            64,
            81,
            104,
            113,
            92,
            49,
            64,
            78,
            87,
            103,
            121,
            120,
            101,
            72,
            92,
            95,
            98,
            112,
            100,
            103,
            99,
        )

    private val CHROMA_QUANT =
        IntArray(64) { 99 }.also { table ->
            val corner = intArrayOf(17, 18, 24, 47, 18, 21, 26, 66, 24, 26, 56, 99, 47, 66, 99, 99)
            corner.forEachIndexed { i, value -> table[i / 4 * 8 + i % 4] = value }
        }

    private val DC_VALUES = IntArray(12) { it }
    private val DC_LUMA_BITS = intArrayOf(0, 1, 5, 1, 1, 1, 1, 1, 1, 0, 0, 0, 0, 0, 0, 0)
    private val DC_CHROMA_BITS = intArrayOf(0, 3, 1, 1, 1, 1, 1, 1, 1, 1, 1, 0, 0, 0, 0, 0)
    private val AC_LUMA_BITS = intArrayOf(0, 2, 1, 3, 3, 2, 4, 3, 5, 5, 4, 4, 0, 0, 1, 0x7D)
    private val AC_CHROMA_BITS = intArrayOf(0, 2, 1, 2, 4, 4, 3, 4, 7, 5, 4, 4, 0, 1, 2, 0x77)

    private val AC_LUMA_VALUES =
        hex(
            "01 02 03 00 04 11 05 12 21 31 41 06 13 51 61 07 22 71 14 32 81 91 a1 08 23 42 b1 c1 15 52 d1 f0 " +
                "24 33 62 72 82 09 0a 16 17 18 19 1a 25 26 27 28 29 2a 34 35 36 37 38 39 3a 43 44 45 46 47 48 49 " +
                "4a 53 54 55 56 57 58 59 5a 63 64 65 66 67 68 69 6a 73 74 75 76 77 78 79 7a 83 84 85 86 87 88 89 " +
                "8a 92 93 94 95 96 97 98 99 9a a2 a3 a4 a5 a6 a7 a8 a9 aa b2 b3 b4 b5 b6 b7 b8 b9 ba c2 c3 c4 c5 " +
                "c6 c7 c8 c9 ca d2 d3 d4 d5 d6 d7 d8 d9 da e1 e2 e3 e4 e5 e6 e7 e8 e9 ea f1 f2 f3 f4 f5 f6 f7 f8 " +
                "f9 fa",
        )

    private val AC_CHROMA_VALUES =
        hex(
            "00 01 02 03 11 04 05 21 31 06 12 41 51 07 61 71 13 22 32 81 08 14 42 91 a1 b1 c1 09 23 33 52 f0 " +
                "15 62 72 d1 0a 16 24 34 e1 25 f1 17 18 19 1a 26 27 28 29 2a 35 36 37 38 39 3a 43 44 45 46 47 48 " +
                "49 4a 53 54 55 56 57 58 59 5a 63 64 65 66 67 68 69 6a 73 74 75 76 77 78 79 7a 82 83 84 85 86 87 " +
                "88 89 8a 92 93 94 95 96 97 98 99 9a a2 a3 a4 a5 a6 a7 a8 a9 aa b2 b3 b4 b5 b6 b7 b8 b9 ba c2 c3 " +
                "c4 c5 c6 c7 c8 c9 ca d2 d3 d4 d5 d6 d7 d8 d9 da e2 e3 e4 e5 e6 e7 e8 e9 ea f2 f3 f4 f5 f6 f7 f8 " +
                "f9 fa",
        )
}
