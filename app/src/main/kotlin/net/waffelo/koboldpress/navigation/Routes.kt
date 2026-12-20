package net.waffelo.koboldpress.navigation

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

/** Everything the home screen can open. Modes and tools that aren't built yet land on a "coming soon" screen. */
@Serializable
enum class Feature {
    Print,
    Collage,
    RoundSticker,
    LabelMaker,
    BatchPrint,
    Poster,
    History,
    ;

    companion object {
        /** The four creation modes shown as large cards (CLAUDE.md §12). */
        val modes: List<Feature> = listOf(Print, Collage, RoundSticker, LabelMaker)

        /** The secondary row under the mode cards. */
        val tools: List<Feature> = listOf(BatchPrint, Poster, History)
    }
}

/** Start destination. */
@Serializable
data object HomeRoute : NavKey

/** Printer status and setup. A stub until the printer screen lands (M1 Task 5). */
@Serializable
data object PrinterRoute : NavKey

/** The editor, where Print starts. */
@Serializable
data object PrintRoute : NavKey

/** Several photos on one sheet. */
@Serializable
data object CollageRoute : NavKey

/** The label form, which hands a finished sheet to the editor. */
@Serializable
data object LabelRoute : NavKey

/** Several photos, a sheet each. */
@Serializable
data object BatchRoute : NavKey

/** Two circles for the pre-cut sticker paper. */
@Serializable
data object StickerRoute : NavKey

/** One big photo over several sheets. */
@Serializable
data object PosterRoute : NavKey

/** Sheets waiting to print. */
@Serializable
data object QueueRoute : NavKey

/** Sheets already printed. */
@Serializable
data object HistoryRoute : NavKey

/** The frames exchanged with the printer. */
@Serializable
data object ProtocolRoute : NavKey

/** Placeholder for a [Feature] that arrives in a later milestone. */
@Serializable
data class ComingSoonRoute(
    val feature: Feature,
) : NavKey
