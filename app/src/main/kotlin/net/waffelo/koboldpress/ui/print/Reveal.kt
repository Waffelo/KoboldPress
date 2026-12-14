package net.waffelo.koboldpress.ui.print

import kotlin.math.max
import kotlin.math.min

// shortcut: a fixed estimate; store the measured step times per printer if it drifts.
internal const val PRINT_SECONDS = 50f

private const val STEP = 0.25f
private const val GAP = 0.03f
private const val CATCH_UP = 4f

// Measured on the printer: paper shows about 29 s after the tap, and is out when the job is done.
private const val FEED_FROM = 0.65f
private const val FEED_HELD = 0.9f

/**
 * How much of the sheet to show after [seconds] more. [reported] is the printer's own progress, 0 to 1.
 * It moves on at the expected speed between reports, but stops short of the next one.
 */
internal fun advance(
    shown: Float,
    reported: Float,
    seconds: Float,
): Float {
    val rate = seconds / PRINT_SECONDS
    if (shown < reported) return min(reported, shown + max((reported - shown) * CATCH_UP * seconds, rate))
    val cap = if (reported >= 1f) 1f else reported + STEP - GAP
    // Slows down as it nears the cap, so that a late report does not look like a stall.
    val ease = ((cap - shown) / STEP).coerceIn(0f, 1f)
    return min(cap, shown + rate * ease)
}

/** How much of the sheet is outside the printer at [progress]. The last part waits until it is [done]. */
internal fun sheetOut(
    progress: Float,
    done: Boolean,
): Float {
    val fed = ((progress - FEED_FROM) / (1f - FEED_FROM)).coerceIn(0f, 1f)
    return if (done) fed else min(fed, FEED_HELD)
}
