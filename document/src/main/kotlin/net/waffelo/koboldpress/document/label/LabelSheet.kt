package net.waffelo.koboldpress.document.label

import net.waffelo.koboldpress.document.editor.Document
import net.waffelo.koboldpress.document.editor.ImageLayer
import net.waffelo.koboldpress.document.editor.PAGE_HEIGHT
import net.waffelo.koboldpress.document.editor.PAGE_WIDTH
import net.waffelo.koboldpress.document.editor.TextLayer
import net.waffelo.koboldpress.document.editor.TextStyle
import net.waffelo.koboldpress.document.editor.Transform

val LABEL_COUNTS = listOf(1, 2, 3, 4, 6, 8)

/** The source name of the cut line's pixels. */
const val CUT_SOURCE = "cut"

private const val MARGIN = 2f
private const val GAP = 1.5f
private const val CUT_HEIGHT = 0.2f
private const val QR_WIDTH_SHARE = 0.45f
private const val BAR_HEIGHT_SHARE = 0.45f
private const val MIN_LINE_MM = 2.5f
private const val MIN_MODULE_MM = 0.4f
private const val HALF = 0.5f

/** One label. [code] is the value to encode; empty for no code. */
data class LabelContent(
    val text: String = "",
    val code: String = "",
    val kind: CodeKind = CodeKind.Qr,
)

/** The sheet, the codes it draws by source name, and what may not be readable on paper. */
class LabelSheet(
    val document: Document,
    val codes: Map<String, CodeMatrix>,
    val smallText: Boolean,
    val smallCode: Boolean,
    /** A value could not be written as its kind of code. */
    val badCode: Boolean,
)

private class Box(
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float,
) {
    fun place(
        width: Float,
        height: Float,
    ) = Transform(left + this.width * HALF, top + this.height * HALF, width, height)
}

/** One horizontal strip per label, with cut lines between. [aspect] is width over height of a text. */
fun labelSheet(
    labels: List<LabelContent>,
    aspect: (TextStyle) -> Float,
): LabelSheet = LabelBuilder(aspect).build(labels)

private class LabelBuilder(
    private val aspect: (TextStyle) -> Float,
) {
    private val layers = mutableListOf<net.waffelo.koboldpress.document.editor.Layer>()
    private val codes = mutableMapOf<String, CodeMatrix>()
    private var smallText = false
    private var smallCode = false
    private var badCode = false

    fun build(labels: List<LabelContent>): LabelSheet {
        val strip = PAGE_HEIGHT / labels.size
        labels.forEachIndexed { index, label ->
            val inner = Box(MARGIN, index * strip + MARGIN, PAGE_WIDTH - 2 * MARGIN, strip - 2 * MARGIN)
            label(index, label, inner)
        }
        for (line in 1 until labels.size) {
            val transform = Transform(PAGE_WIDTH / 2, line * strip, PAGE_WIDTH, CUT_HEIGHT)
            layers += ImageLayer(layers.size + 1, CUT_SOURCE, 1, 1, transform, locked = true)
        }
        return LabelSheet(Document(layers = layers), codes, smallText, smallCode, badCode)
    }

    private fun label(
        index: Int,
        label: LabelContent,
        inner: Box,
    ) {
        val matrix = encodeCode(label.kind, label.code)
        if (label.code.isNotEmpty() && matrix == null) badCode = true
        var textBox = inner
        if (matrix != null) {
            val alone = label.text.isBlank()
            val codeBox =
                if (label.kind == CodeKind.Qr) {
                    val width = if (alone) inner.width else inner.width * QR_WIDTH_SHARE
                    textBox = Box(inner.left + width + GAP, inner.top, inner.width - width - GAP, inner.height)
                    Box(inner.left, inner.top, width, inner.height)
                } else {
                    val height = if (alone) inner.height else inner.height * BAR_HEIGHT_SHARE
                    textBox = Box(inner.left, inner.top, inner.width, inner.height - height - GAP)
                    Box(inner.left, inner.top + inner.height - height, inner.width, height)
                }
            code(index, label.kind, matrix, codeBox)
        }
        if (label.text.isNotBlank()) text(label.text.trim(), textBox)
    }

    private fun code(
        index: Int,
        kind: CodeKind,
        matrix: CodeMatrix,
        box: Box,
    ) {
        val source = "code-$index"
        codes[source] = matrix
        // A QR code stays square; a barcode may be any height.
        val side = minOf(box.width, box.height)
        val width = if (kind == CodeKind.Qr) side else box.width
        val height = if (kind == CodeKind.Qr) side else box.height
        if (width / matrix.width < MIN_MODULE_MM) smallCode = true
        layers += ImageLayer(layers.size + 1, source, matrix.width, matrix.height, box.place(width, height))
    }

    /** As large as fits the box. */
    private fun text(
        text: String,
        box: Box,
    ) {
        val style = TextStyle(text)
        val ratio = aspect(style)
        val height = minOf(box.height, box.width / ratio)
        if (height / (text.count { it == '\n' } + 1) < MIN_LINE_MM) smallText = true
        layers += TextLayer(layers.size + 1, style, box.place(height * ratio, height))
    }
}
