package net.waffelo.koboldpress.document.label

import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import kotlin.test.Test
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val SCALE = 4
private const val BAR_ROWS = 60
private const val BLACK = 0xFF000000.toInt()
private const val WHITE = 0xFFFFFFFF.toInt()

class CodesTest {
    private val values =
        mapOf(
            CodeKind.Qr to "Kobold 1",
            CodeKind.DataMatrix to "Kobold 1",
            CodeKind.Aztec to "Kobold 1",
            CodeKind.Pdf417 to "Kobold 1",
            CodeKind.Code128 to "Kobold 1",
            CodeKind.Code39 to "KOBOLD 1",
            CodeKind.Ean13 to "400638133393",
            CodeKind.Ean8 to "9638507",
            CodeKind.UpcA to "03600029145",
            CodeKind.Itf to "123456",
            CodeKind.Codabar to "123456",
        )

    private fun read(matrix: CodeMatrix): String {
        val tall = if (matrix.height == 1) BAR_ROWS else SCALE
        val width = matrix.width * SCALE
        val height = matrix.height * tall
        val pixels =
            IntArray(width * height) {
                if (matrix.dark[it / width / tall * matrix.width + it % width / SCALE]) BLACK else WHITE
            }
        val image = BinaryBitmap(HybridBinarizer(RGBLuminanceSource(width, height, pixels)))
        return MultiFormatReader().decode(image, mapOf(DecodeHintType.TRY_HARDER to true)).text
    }

    @Test
    fun `every kind of code can be read back`() {
        for (kind in CodeKind.entries) {
            val value = values.getValue(kind)
            val text = read(checkNotNull(encodeCode(kind, value)) { "$kind" })
            assertTrue(value in text, "$kind read $text")
        }
    }

    @Test
    fun `a wrong value is refused`() {
        assertNull(encodeCode(CodeKind.Ean13, "12"))
        assertNull(encodeCode(CodeKind.DataMatrix, "щ"))
    }
}
