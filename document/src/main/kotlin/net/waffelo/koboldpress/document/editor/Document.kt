package net.waffelo.koboldpress.document.editor

import kotlinx.serialization.Serializable
import net.waffelo.koboldpress.document.PageSize

const val PAGE_WIDTH = PageSize.WIDTH_MM.toFloat()
const val PAGE_HEIGHT = PageSize.HEIGHT_MM.toFloat()
const val WHITE = 0xFFFFFFFF.toInt()
const val BLACK = 0xFF000000.toInt()

private const val FULL_TURN = 360f
private const val QUARTER = 90f
private const val ADDED_SHARE = 0.6f
private const val OFFSET_STEP = 3f
private const val OFFSET_STEPS = 4

/** Where a layer sits, in millimetres: its centre, size before rotation, and clockwise degrees. */
@Serializable
data class Transform(
    val cx: Float,
    val cy: Float,
    val width: Float,
    val height: Float,
    val rotation: Float = 0f,
    val flipH: Boolean = false,
    val flipV: Boolean = false,
)

/** The shown part of a photo, as fractions of its width and height. */
@Serializable
data class Crop(
    val left: Float = 0f,
    val top: Float = 0f,
    val right: Float = 1f,
    val bottom: Float = 1f,
)

/** Something on the page. */
@Serializable
sealed interface Layer {
    val id: Int
    val transform: Transform
    val locked: Boolean
    val hidden: Boolean

    /** A copy with the parts every layer has changed. */
    fun with(
        id: Int = this.id,
        transform: Transform = this.transform,
        locked: Boolean = this.locked,
        hidden: Boolean = this.hidden,
    ): Layer
}

/** A photo on the page. [source] names the pixels; [sourceWidth] and [sourceHeight] are its size. */
@Serializable
data class ImageLayer(
    override val id: Int,
    val source: String,
    val sourceWidth: Int,
    val sourceHeight: Int,
    override val transform: Transform,
    val crop: Crop = Crop(),
    val adjustments: Adjustments = Adjustments(),
    override val locked: Boolean = false,
    override val hidden: Boolean = false,
) : Layer {
    override fun with(
        id: Int,
        transform: Transform,
        locked: Boolean,
        hidden: Boolean,
    ): Layer = copy(id = id, transform = transform, locked = locked, hidden = hidden)
}

@Serializable
enum class TextAlignment { Left, Center, Right }

/** How a text looks. [font] names it for the renderer; [outline] is a colour, or null for none. */
@Serializable
data class TextStyle(
    val text: String = "",
    val font: String = "NotoSans",
    val color: Int = BLACK,
    val outline: Int? = null,
    val shadow: Boolean = false,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val align: TextAlignment = TextAlignment.Center,
)

/** Text on the page. The renderer scales it into [transform], so resizing never stretches the letters. */
@Serializable
data class TextLayer(
    override val id: Int,
    val style: TextStyle,
    override val transform: Transform,
    override val locked: Boolean = false,
    override val hidden: Boolean = false,
) : Layer {
    override fun with(
        id: Int,
        transform: Transform,
        locked: Boolean,
        hidden: Boolean,
    ): Layer = copy(id = id, transform = transform, locked = locked, hidden = hidden)
}

/** A loaded photo that can be put on a page. */
data class Photo(
    val source: String,
    val width: Int,
    val height: Int,
)

/** The sheet being edited. Immutable: every command returns a new one. Layers run from bottom to top. */
@Serializable
@Suppress("TooManyFunctions") // one per edit command
data class Document(
    val background: Int = WHITE,
    val layers: List<Layer> = emptyList(),
) {
    private val nextId: Int get() = (layers.maxOfOrNull { it.id } ?: 0) + 1

    fun layer(id: Int): Layer? = layers.firstOrNull { it.id == id }

    /** The first photo covers the page; later ones are smaller, stepped so that they don't hide each other. */
    fun addPhoto(
        source: String,
        width: Int,
        height: Int,
    ): Document {
        val blank = Transform(PAGE_WIDTH / 2, PAGE_HEIGHT / 2, width.toFloat(), height.toFloat())
        val transform =
            if (layers.isEmpty()) {
                // A landscape photo is turned so that it suits the portrait sheet.
                placed(blank.copy(rotation = if (width > height) QUARTER else 0f), fill = true)
            } else {
                val fitted = placed(blank, fill = false)
                val shift = (layers.size % OFFSET_STEPS - 1) * OFFSET_STEP
                fitted.copy(
                    cx = fitted.cx + shift,
                    cy = fitted.cy + shift,
                    width = fitted.width * ADDED_SHARE,
                    height = fitted.height * ADDED_SHARE,
                )
            }
        return copy(layers = layers + ImageLayer(nextId, source, width, height, transform))
    }

    fun addText(
        style: TextStyle,
        width: Float,
        height: Float,
    ): Document {
        val transform = Transform(PAGE_WIDTH / 2, PAGE_HEIGHT / 2, width, height)
        return copy(layers = layers + TextLayer(nextId, style, transform))
    }

    /** New words or a new look, at the same place and turn, in a box of the new size. */
    fun setText(
        id: Int,
        style: TextStyle,
        width: Float,
        height: Float,
    ): Document =
        edit(id) {
            if (it is TextLayer) {
                it.copy(style = style, transform = it.transform.copy(width = width, height = height))
            } else {
                it
            }
        }

    /** Centres the layer and sizes it to cover the page ([fill]) or to show all of it. */
    fun fit(
        id: Int,
        fill: Boolean,
    ): Document = edit(id) { it.with(transform = placed(it.transform, fill)) }

    fun delete(id: Int): Document = copy(layers = layers.filterNot { it.id == id && !it.locked })

    fun duplicate(id: Int): Document {
        val index = layers.indexOfFirst { it.id == id }
        if (index < 0) return this
        val original = layers[index]
        val moved =
            original.transform.copy(
                cx = original.transform.cx + OFFSET_STEP,
                cy = original.transform.cy + OFFSET_STEP,
            )
        val copy = original.with(id = nextId, transform = moved, locked = false)
        return copy(layers = layers.subList(0, index + 1) + copy + layers.subList(index + 1, layers.size))
    }

    /** Moves the layer [steps] up (positive) or down the stack. */
    fun move(
        id: Int,
        steps: Int,
    ): Document {
        val index = layers.indexOfFirst { it.id == id }
        if (index < 0) return this
        val next = layers.toMutableList()
        val layer = next.removeAt(index)
        next.add((index + steps).coerceIn(0, next.size), layer)
        return copy(layers = next)
    }

    fun setLocked(
        id: Int,
        locked: Boolean,
    ): Document = copy(layers = layers.map { if (it.id == id) it.with(locked = locked) else it })

    fun setHidden(
        id: Int,
        hidden: Boolean,
    ): Document = copy(layers = layers.map { if (it.id == id) it.with(hidden = hidden) else it })

    fun setTransform(
        id: Int,
        transform: Transform,
    ): Document = edit(id) { it.with(transform = transform) }

    fun setRotation(
        id: Int,
        degrees: Float,
    ): Document = edit(id) { it.with(transform = it.transform.copy(rotation = degrees.mod(FULL_TURN))) }

    fun rotate90(
        id: Int,
        clockwise: Boolean,
    ): Document {
        val rotation = layer(id)?.transform?.rotation ?: return this
        return setRotation(id, rotation + if (clockwise) QUARTER else -QUARTER)
    }

    /** Mirrors what is on screen: the layer's own flip plus the opposite rotation. */
    fun flip(
        id: Int,
        horizontal: Boolean,
    ): Document =
        edit(id) {
            val t = it.transform
            val rotation = (-t.rotation).mod(FULL_TURN)
            it.with(
                transform =
                    if (horizontal) {
                        t.copy(flipH = !t.flipH, rotation = rotation)
                    } else {
                        t.copy(flipV = !t.flipV, rotation = rotation)
                    },
            )
        }

    /** The kept part of the photo stays where it was, at the same scale. */
    fun crop(
        id: Int,
        crop: Crop,
    ): Document = edit(id) { if (it is ImageLayer) it.cropped(crop) else it }

    fun adjust(
        id: Int,
        adjustments: Adjustments,
    ): Document = edit(id) { if (it is ImageLayer) it.copy(adjustments = adjustments) else it }

    private fun edit(
        id: Int,
        change: (Layer) -> Layer,
    ): Document = copy(layers = layers.map { if (it.id == id && !it.locked) change(it) else it })
}

/** [transform] centred on the page, keeping its proportions and nearest quarter turn. */
private fun placed(
    transform: Transform,
    fill: Boolean,
): Transform {
    val turns =
        kotlin.math
            .round(transform.rotation / QUARTER)
            .toInt()
            .mod(4)
    val sideways = turns % 2 == 1
    val horizontal = PAGE_WIDTH / if (sideways) transform.height else transform.width
    val vertical = PAGE_HEIGHT / if (sideways) transform.width else transform.height
    val scale = if (fill) maxOf(horizontal, vertical) else minOf(horizontal, vertical)
    return transform.copy(
        cx = PAGE_WIDTH / 2,
        cy = PAGE_HEIGHT / 2,
        width = transform.width * scale,
        height = transform.height * scale,
        rotation = turns * QUARTER,
    )
}
