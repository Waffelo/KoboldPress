package net.waffelo.koboldpress.ui.components

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.graphics.shapes.RoundedPolygon
import net.waffelo.koboldpress.R
import net.waffelo.koboldpress.navigation.Feature

@get:StringRes
val Feature.titleRes: Int
    get() =
        when (this) {
            Feature.Print -> R.string.feature_print_title
            Feature.Collage -> R.string.feature_collage_title
            Feature.RoundSticker -> R.string.feature_round_sticker_title
            Feature.LabelMaker -> R.string.feature_label_maker_title
            Feature.BatchPrint -> R.string.feature_batch_print_title
            Feature.Poster -> R.string.feature_poster_title
            Feature.History -> R.string.feature_history_title
        }

@get:StringRes
val Feature.descriptionRes: Int
    get() =
        when (this) {
            Feature.Print -> R.string.feature_print_description
            Feature.Collage -> R.string.feature_collage_description
            Feature.RoundSticker -> R.string.feature_round_sticker_description
            Feature.LabelMaker -> R.string.feature_label_maker_description
            Feature.BatchPrint -> R.string.feature_batch_print_description
            Feature.Poster -> R.string.feature_poster_description
            Feature.History -> R.string.feature_history_description
        }

@get:DrawableRes
val Feature.iconRes: Int
    get() =
        when (this) {
            Feature.Print -> R.drawable.ic_photo
            Feature.Collage -> R.drawable.ic_dashboard
            Feature.RoundSticker -> R.drawable.ic_sticker
            Feature.LabelMaker -> R.drawable.ic_label
            Feature.BatchPrint -> R.drawable.ic_burst_mode
            Feature.Poster -> R.drawable.ic_grid_on
            Feature.History -> R.drawable.ic_history
        }

/**
 * Each feature owns a Material 3 Expressive shape, so the four modes are recognisable at a glance:
 * a sunny burst for a photo, a four-sided cookie for tiles, a scalloped seal for the round sticker
 * and a slanted tag for labels.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
val Feature.badgeShape: RoundedPolygon
    get() =
        when (this) {
            Feature.Print -> MaterialShapes.Cookie9Sided
            Feature.Collage -> MaterialShapes.Cookie4Sided
            Feature.RoundSticker -> MaterialShapes.Cookie12Sided
            Feature.LabelMaker -> MaterialShapes.Slanted
            Feature.BatchPrint -> MaterialShapes.Cookie6Sided
            Feature.Poster -> MaterialShapes.Cookie4Sided
            Feature.History -> MaterialShapes.Circle
        }

/** The shape every badge morphs into while pressed. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
val PressedBadgeShape: RoundedPolygon
    get() = MaterialShapes.Circle

val Feature.colors: FeatureColors
    @Composable
    @ReadOnlyComposable
    get() {
        val scheme = MaterialTheme.colorScheme
        return when (this) {
            Feature.Print -> {
                FeatureColors(scheme.primaryContainer, scheme.onPrimaryContainer, scheme.primary, scheme.onPrimary)
            }

            Feature.Collage -> {
                FeatureColors(
                    scheme.secondaryContainer,
                    scheme.onSecondaryContainer,
                    scheme.secondary,
                    scheme.onSecondary,
                )
            }

            Feature.RoundSticker -> {
                FeatureColors(scheme.tertiaryContainer, scheme.onTertiaryContainer, scheme.tertiary, scheme.onTertiary)
            }

            Feature.LabelMaker -> {
                FeatureColors(
                    scheme.surfaceContainerHighest,
                    scheme.onSurface,
                    scheme.inverseSurface,
                    scheme.inverseOnSurface,
                )
            }

            Feature.BatchPrint, Feature.Poster, Feature.History -> {
                FeatureColors(
                    scheme.surfaceContainerHigh,
                    scheme.onSurface,
                    scheme.secondaryContainer,
                    scheme.onSecondaryContainer,
                )
            }
        }
    }
