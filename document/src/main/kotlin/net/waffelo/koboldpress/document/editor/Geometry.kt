package net.waffelo.koboldpress.document.editor

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.round
import kotlin.math.sin

/** The smallest side of a layer, in millimetres. */
const val MIN_SIZE = 3f

private const val MAX_SIZE = PAGE_HEIGHT * 10
private const val SNAP_DISTANCE = 1f
private const val SNAP_DEGREES = 4f
private const val QUARTER = 90f
private const val FULL_TURN = 360f
private const val MARGIN = 2f

data class Point(
    val x: Float,
    val y: Float,
)

/** Clockwise from the top left; [sx] and [sy] point from the centre to the corner. */
enum class Corner(
    val sx: Int,
    val sy: Int,
) {
    TopLeft(-1, -1),
    TopRight(1, -1),
    BottomRight(1, 1),
    BottomLeft(-1, 1),
}

/** [x], [y] as seen in a frame turned by [degrees] clockwise. */
internal fun turn(
    x: Float,
    y: Float,
    degrees: Float,
): Point {
    val radians = Math.toRadians(degrees.toDouble())
    val cos = cos(radians).toFloat()
    val sin = sin(radians).toFloat()
    return Point(x * cos - y * sin, x * sin + y * cos)
}

fun Transform.contains(
    x: Float,
    y: Float,
): Boolean {
    val local = turn(x - cx, y - cy, -rotation)
    return abs(local.x) <= width / 2 && abs(local.y) <= height / 2
}

/** The page positions of the four corners, in [Corner] order. */
fun Transform.corners(): List<Point> =
    Corner.entries.map {
        val offset = turn(it.sx * width / 2, it.sy * height / 2, rotation)
        Point(cx + offset.x, cy + offset.y)
    }

/** The topmost visible layer under the point. */
fun Document.layerAt(
    x: Float,
    y: Float,
): ImageLayer? = layers.lastOrNull { !it.hidden && it.transform.contains(x, y) }

/** Drags [corner] to [to]; the opposite corner stays put. */
fun Transform.resize(
    corner: Corner,
    to: Point,
    keepAspect: Boolean,
): Transform {
    val anchor = corners()[(corner.ordinal + 2) % Corner.entries.size]
    val local = turn(to.x - anchor.x, to.y - anchor.y, -rotation)
    var newWidth = local.x * corner.sx
    var newHeight = local.y * corner.sy
    if (keepAspect) {
        // How far along the diagonal the finger is.
        val scale = (newWidth * width + newHeight * height) / (width * width + height * height)
        val smallest = MIN_SIZE / minOf(width, height)
        newWidth = width * scale.coerceAtLeast(smallest)
        newHeight = height * scale.coerceAtLeast(smallest)
    }
    newWidth = newWidth.coerceIn(MIN_SIZE, MAX_SIZE)
    newHeight = newHeight.coerceIn(MIN_SIZE, MAX_SIZE)
    val centre = turn(corner.sx * newWidth / 2, corner.sy * newHeight / 2, rotation)
    return copy(cx = anchor.x + centre.x, cy = anchor.y + centre.y, width = newWidth, height = newHeight)
}

/** One step of a move, pinch and twist. */
fun Transform.pinch(
    zoom: Float,
    degrees: Float,
    panX: Float,
    panY: Float,
): Transform {
    val scale = zoom.coerceIn(MIN_SIZE / minOf(width, height), maxOf(MAX_SIZE / maxOf(width, height), 1f))
    val next =
        copy(
            cx = cx + panX,
            cy = cy + panY,
            width = width * scale,
            height = height * scale,
            rotation = (rotation + degrees).mod(FULL_TURN),
        )
    return next.keptInReach()
}

/** A layer may hang off the page, but a strip of its bounding box stays on it, so that it can be taken back. */
private fun Transform.keptInReach(): Transform {
    val corners = corners()
    val halfWidth = (corners.maxOf { it.x } - corners.minOf { it.x }) / 2
    val halfHeight = (corners.maxOf { it.y } - corners.minOf { it.y }) / 2
    return copy(
        cx = cx.coerceIn(MIN_SIZE - halfWidth, PAGE_WIDTH + halfWidth - MIN_SIZE),
        cy = cy.coerceIn(MIN_SIZE - halfHeight, PAGE_HEIGHT + halfHeight - MIN_SIZE),
    )
}

/** A snapped position and the guide lines it sits on: x of the [vertical] ones, y of the [horizontal] ones. */
data class Snapped(
    val transform: Transform,
    val vertical: List<Float> = emptyList(),
    val horizontal: List<Float> = emptyList(),
)

/** Pulls a dragged layer onto the page's centre, edges and margins, the [others] and, if [turning], right angles. */
fun snap(
    transform: Transform,
    others: List<Transform>,
    turning: Boolean = true,
): Snapped {
    val nearest = round(transform.rotation / QUARTER) * QUARTER
    val turned =
        if (turning && abs(transform.rotation - nearest) <= SNAP_DEGREES) {
            transform.copy(rotation = nearest.mod(FULL_TURN))
        } else {
            transform
        }
    val corners = turned.corners()
    val boxes = others.map { it.corners() }
    val x =
        snapAxis(
            listOf(corners.minOf { it.x }, turned.cx, corners.maxOf { it.x }),
            targets(PAGE_WIDTH, boxes.map { box -> box.map { it.x } }),
        )
    val y =
        snapAxis(
            listOf(corners.minOf { it.y }, turned.cy, corners.maxOf { it.y }),
            targets(PAGE_HEIGHT, boxes.map { box -> box.map { it.y } }),
        )
    return Snapped(
        turned.copy(cx = turned.cx + (x?.first ?: 0f), cy = turned.cy + (y?.first ?: 0f)),
        listOfNotNull(x?.second),
        listOfNotNull(y?.second),
    )
}

private fun targets(
    page: Float,
    boxes: List<List<Float>>,
): List<Float> =
    listOf(page / 2, 0f, page, MARGIN, page - MARGIN) +
        boxes.flatMap { listOf(it.min(), (it.min() + it.max()) / 2, it.max()) }

/** The smallest shift that puts one of [edges] on one of [targets], with that target. */
private fun snapAxis(
    edges: List<Float>,
    targets: List<Float>,
): Pair<Float, Float>? =
    targets
        .flatMap { target -> edges.map { (target - it) to target } }
        .filter { abs(it.first) <= SNAP_DISTANCE }
        .minByOrNull { abs(it.first) }
