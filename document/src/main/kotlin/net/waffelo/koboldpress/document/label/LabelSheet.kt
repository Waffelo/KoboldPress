// The code size shares are named by the enum entries that hold them.
@file:Suppress("MagicNumber")

package net.waffelo.koboldpress.document.label

import net.waffelo.koboldpress.document.editor.Document
import net.waffelo.koboldpress.document.editor.ImageLayer
import net.waffelo.koboldpress.document.editor.Layer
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
private const val EDGE_MARGIN = 1.5f
private const val MIN_MARGIN = 0.8f
private const val MARGIN_SHARE = 0.1f
private const val MAX_WRAP = 3
private const val MAX_WRAPPED_WORDS = 20
private const val MIN_LINE_MM = 2.5f
private const val MIN_MODULE_MM = 0.4f
private const val HALF = 0.5f

/** Where the text sits, seen from the code. */
enum class TextPlace { Above, Below, Left, Right }

/** How much of a label the code may take. */
enum class CodeSize(
    internal val share: Float,
) {
    Small(0.3f),
    Medium(0.45f),
    Large(0.65f),
}

/** What all labels of a sheet share. [style]'s text is not used; a null [place] suits the kind of code. */
data class LabelLook(
    val style: TextStyle = TextStyle(),
    val place: TextPlace? = null,
    val codeSize: CodeSize = CodeSize.Medium,
)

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
    look: LabelLook = LabelLook(),
    aspect: (TextStyle) -> Float,
): LabelSheet = LabelBuilder(look, aspect).build(labels)

private class LabelBuilder(
    private val look: LabelLook,
    private val aspect: (TextStyle) -> Float,
) {
    private val layers = mutableListOf<Layer>()
    private val codes = mutableMapOf<String, CodeMatrix>()
    private var smallText = false
    private var smallCode = false
    private var badCode = false

    fun build(labels: List<LabelContent>): LabelSheet {
        val strip = PAGE_HEIGHT / labels.size
        val margin = (strip * MARGIN_SHARE).coerceIn(MIN_MARGIN, MARGIN)
        labels.forEachIndexed { index, label ->
            // The page edge may be trimmed; a cut line may not.
            val top = if (index == 0) maxOf(margin, EDGE_MARGIN) else margin
            val bottom = if (index == labels.lastIndex) maxOf(margin, EDGE_MARGIN) else margin
            val inner = Box(MARGIN, index * strip + top, PAGE_WIDTH - 2 * MARGIN, strip - top - bottom)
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
        val words = label.text.trim()
        when {
            matrix == null -> {
                if (words.isNotEmpty()) text(words, inner)
            }

            words.isEmpty() -> {
                code(index, label.kind, matrix, inner)
            }

            else -> {
                val (codeBox, textBox) = split(inner, label.kind, matrix)
                code(index, label.kind, matrix, codeBox)
                text(words, textBox)
            }
        }
    }

    /** The boxes for the code and for the text. A code takes no more than it can use. */
    private fun split(
        inner: Box,
        kind: CodeKind,
        matrix: CodeMatrix,
    ): Pair<Box, Box> {
        val place = look.place ?: if (kind.linear) TextPlace.Above else TextPlace.Right
        val share = look.codeSize.share
        val beside = place == TextPlace.Left || place == TextPlace.Right
        val shape = matrix.width.toFloat() / matrix.height
        return if (beside) {
            val usable = if (kind.linear) inner.width else inner.height * shape
            val width = minOf(inner.width * share, usable)
            val rest = inner.width - width - GAP
            if (place == TextPlace.Right) {
                Box(inner.left, inner.top, width, inner.height) to
                    Box(inner.left + width + GAP, inner.top, rest, inner.height)
            } else {
                Box(inner.left + rest + GAP, inner.top, width, inner.height) to
                    Box(inner.left, inner.top, rest, inner.height)
            }
        } else {
            val usable = if (kind.linear) inner.height else inner.width / shape
            val height = minOf(inner.height * share, usable)
            val rest = inner.height - height - GAP
            if (place == TextPlace.Above) {
                Box(inner.left, inner.top + rest + GAP, inner.width, height) to
                    Box(inner.left, inner.top, inner.width, rest)
            } else {
                Box(inner.left, inner.top, inner.width, height) to
                    Box(inner.left, inner.top + height + GAP, inner.width, rest)
            }
        }
    }

    private fun code(
        index: Int,
        kind: CodeKind,
        matrix: CodeMatrix,
        box: Box,
    ) {
        val source = "code-$index"
        codes[source] = matrix
        // A 2D code keeps its shape; a barcode may be any height.
        val module = minOf(box.width / matrix.width, box.height / matrix.height)
        val width = if (kind.linear) box.width else module * matrix.width
        val height = if (kind.linear) box.height else module * matrix.height
        if (width / matrix.width < MIN_MODULE_MM) smallCode = true
        layers += ImageLayer(layers.size + 1, source, matrix.width, matrix.height, box.place(width, height))
    }

    /** As large as fits the box, broken into lines where that makes the letters bigger. */
    private fun text(
        text: String,
        box: Box,
    ) {
        var best = text
        var bestLine = 0f
        var bestHeight = 0f
        for (candidate in breaks(text)) {
            val ratio = aspect(look.style.copy(text = candidate))
            val height = minOf(box.height, box.width / ratio)
            val line = height / (candidate.count { it == '\n' } + 1)
            if (line > bestLine) {
                best = candidate
                bestLine = line
                bestHeight = height
            }
        }
        if (bestLine < MIN_LINE_MM) smallText = true
        val style = look.style.copy(text = best)
        layers += TextLayer(layers.size + 1, style, box.place(bestHeight * aspect(style), bestHeight))
    }
}

/** The text as typed and, if it is one line, every way to break it between words into up to three. */
private fun breaks(text: String): List<String> {
    val words = text.split(' ').filter { it.isNotEmpty() }
    // Every break is measured, so a pasted paragraph is left as it is.
    if ('\n' in text || words.size > MAX_WRAPPED_WORDS) return listOf(text)

    fun split(
        from: Int,
        lines: Int,
    ): List<String> {
        val rest = words.drop(from).joinToString(" ")
        if (lines == 1) return listOf(rest)
        return (from + 1..words.size - lines + 1).flatMap { end ->
            val first = words.subList(from, end).joinToString(" ")
            split(end, lines - 1).map { first + "\n" + it }
        }
    }
    return (1..minOf(MAX_WRAP, words.size)).flatMap { split(0, it) }
}
