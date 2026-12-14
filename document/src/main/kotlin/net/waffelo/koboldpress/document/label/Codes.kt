// Quiet zone widths come from each code standard; the enum names them.
@file:Suppress("MagicNumber")

package net.waffelo.koboldpress.document.label

import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatWriter
import com.google.zxing.WriterException

/** [quiet] is the empty border in modules. A [linear] code is one row of bars. */
enum class CodeKind(
    internal val format: BarcodeFormat,
    internal val quiet: Int,
    val linear: Boolean = false,
) {
    Qr(BarcodeFormat.QR_CODE, 4),
    DataMatrix(BarcodeFormat.DATA_MATRIX, 1),
    Aztec(BarcodeFormat.AZTEC, 1),
    Pdf417(BarcodeFormat.PDF_417, 2),
    Code128(BarcodeFormat.CODE_128, 10, linear = true),
    Code39(BarcodeFormat.CODE_39, 10, linear = true),
    Ean13(BarcodeFormat.EAN_13, 11, linear = true),
    Ean8(BarcodeFormat.EAN_8, 7, linear = true),
    UpcA(BarcodeFormat.UPC_A, 9, linear = true),
    Itf(BarcodeFormat.ITF, 10, linear = true),
    Codabar(BarcodeFormat.CODABAR, 10, linear = true),
}

/** A code as modules, quiet zone included, row by row. A barcode is one row high. */
class CodeMatrix(
    val width: Int,
    val height: Int,
    val dark: BooleanArray,
)

/** Null if the value cannot be written in this kind of code. */
fun encodeCode(
    kind: CodeKind,
    value: String,
): CodeMatrix? {
    // Data Matrix would garble anything outside Latin-1 without saying so.
    val garbled = kind == CodeKind.DataMatrix && !Charsets.ISO_8859_1.newEncoder().canEncode(value)
    if (value.isEmpty() || garbled) return null
    val hints =
        buildMap<EncodeHintType, Any> {
            put(EncodeHintType.MARGIN, 0)
            if (kind == CodeKind.Qr || kind == CodeKind.Aztec || kind == CodeKind.Pdf417) {
                put(EncodeHintType.CHARACTER_SET, "UTF-8")
            }
        }
    return try {
        // A size of 1 asks for the smallest matrix: one cell per module.
        val bits = MultiFormatWriter().encode(value, kind.format, 1, 1, hints)
        // Not every writer draws the quiet zone, so it is added here.
        val side = kind.quiet
        val top = if (kind.linear) 0 else kind.quiet
        val width = bits.width + 2 * side
        val height = bits.height + 2 * top
        val dark =
            BooleanArray(width * height) {
                val x = it % width - side
                val y = it / width - top
                x in 0 until bits.width && y in 0 until bits.height && bits[x, y]
            }
        CodeMatrix(width, height, dark)
    } catch (_: IllegalArgumentException) {
        null
    } catch (_: WriterException) {
        null
    }
}

/** What a phone reads to join a Wi-Fi network. */
fun wifiPayload(
    ssid: String,
    password: String,
): String {
    fun escape(text: String) = text.replace(Regex("""[\\;,:"]""")) { "\\" + it.value }
    val security = if (password.isEmpty()) "T:nopass" else "T:WPA;P:${escape(password)}"
    return "WIFI:$security;S:${escape(ssid)};;"
}
