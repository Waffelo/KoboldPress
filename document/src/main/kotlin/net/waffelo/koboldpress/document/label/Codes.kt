package net.waffelo.koboldpress.document.label

import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatWriter
import com.google.zxing.WriterException

/** The quiet zone, in modules on each side. QR needs 4, Code 128 needs 10. */
private const val QR_QUIET = 4
private const val BAR_QUIET = 10

enum class CodeKind { Qr, Code128 }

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
    if (value.isEmpty()) return null
    val qr = kind == CodeKind.Qr
    val format = if (qr) BarcodeFormat.QR_CODE else BarcodeFormat.CODE_128
    val hints =
        buildMap<EncodeHintType, Any> {
            put(EncodeHintType.MARGIN, if (qr) QR_QUIET else BAR_QUIET)
            if (qr) put(EncodeHintType.CHARACTER_SET, "UTF-8")
        }
    return try {
        // A size of 1 asks for the smallest matrix: one cell per module.
        val bits = MultiFormatWriter().encode(value, format, 1, 1, hints)
        val dark = BooleanArray(bits.width * bits.height) { bits[it % bits.width, it / bits.width] }
        CodeMatrix(bits.width, bits.height, dark)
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
    fun escape(text: String) = text.replace(Regex("""[\;,:"]""")) { "\\" + it.value }
    val security = if (password.isEmpty()) "T:nopass" else "T:WPA;P:${escape(password)}"
    return "WIFI:$security;S:${escape(ssid)};;"
}
