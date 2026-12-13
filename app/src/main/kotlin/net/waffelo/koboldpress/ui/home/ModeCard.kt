package net.waffelo.koboldpress.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import net.waffelo.koboldpress.navigation.Feature
import net.waffelo.koboldpress.ui.components.MorphingShapeBadge
import net.waffelo.koboldpress.ui.components.PressedBadgeShape
import net.waffelo.koboldpress.ui.components.badgeShape
import net.waffelo.koboldpress.ui.components.colors
import net.waffelo.koboldpress.ui.components.descriptionRes
import net.waffelo.koboldpress.ui.components.iconRes
import net.waffelo.koboldpress.ui.components.rememberPressProgress
import net.waffelo.koboldpress.ui.components.titleRes

private val ModeCardCorner = 32.dp
private val ModeCardPressedCorner = 20.dp
private const val MODE_CARD_PRESSED_SCALE = 0.95f
private val ToolCardCorner = 28.dp
private val ToolCardPressedCorner = 16.dp
private const val TOOL_CARD_PRESSED_SCALE = 0.96f

/**
 * Applies the shared Expressive press feedback: the tile squishes (scales down) and its corners
 * tighten while pressed, both springing back on release. Reads [progress] in the layer block only.
 */
private fun Modifier.squishOnPress(
    progress: () -> Float,
    corner: Dp,
    pressedCorner: Dp,
    pressedScale: Float,
): Modifier =
    graphicsLayer {
        val p = progress()
        val scale = lerp(1f, pressedScale, p)
        scaleX = scale
        scaleY = scale
        shape = RoundedCornerShape(lerp(corner, pressedCorner, p))
        clip = true
    }

private fun lerp(
    start: Dp,
    stop: Dp,
    fraction: Float,
): Dp = Dp(lerp(start.value, stop.value, fraction))

/**
 * One of the four large creation-mode tiles on the home screen: a shape badge with the mode's
 * icon, the title and a one-line description, all in the mode's own tonal colours.
 */
@Composable
fun ModeCard(
    feature: Feature,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = feature.colors
    val interactionSource = remember { MutableInteractionSource() }
    val press = rememberPressProgress(interactionSource)
    Column(
        modifier =
            modifier
                .heightIn(min = 196.dp)
                .squishOnPress({ press.value }, ModeCardCorner, ModeCardPressedCorner, MODE_CARD_PRESSED_SCALE)
                .drawBehind { drawRect(colors.container) }
                .clickable(
                    interactionSource = interactionSource,
                    indication = ripple(color = colors.content),
                    role = Role.Button,
                    onClick = onClick,
                ).padding(20.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        MorphingShapeBadge(
            shape = feature.badgeShape,
            pressedShape = PressedBadgeShape,
            color = colors.badge,
            progress = { press.value },
            modifier = Modifier.size(72.dp),
        ) {
            Icon(
                painter = painterResource(feature.iconRes),
                contentDescription = null,
                tint = colors.onBadge,
                modifier = Modifier.size(32.dp),
            )
        }
        Spacer(Modifier.size(20.dp))
        Column {
            Text(
                text = stringResource(feature.titleRes),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                color = colors.content,
            )
            Spacer(Modifier.size(4.dp))
            Text(
                text = stringResource(feature.descriptionRes),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.content.copy(alpha = 0.8f),
            )
        }
    }
}

/** A smaller tile for the secondary row (Batch print, History). */
@Composable
fun ToolCard(
    feature: Feature,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = feature.colors
    val interactionSource = remember { MutableInteractionSource() }
    val press = rememberPressProgress(interactionSource)
    Row(
        modifier =
            modifier
                .heightIn(min = 80.dp)
                .squishOnPress({ press.value }, ToolCardCorner, ToolCardPressedCorner, TOOL_CARD_PRESSED_SCALE)
                .drawBehind { drawRect(colors.container) }
                .clickable(
                    interactionSource = interactionSource,
                    indication = ripple(color = colors.content),
                    role = Role.Button,
                    onClick = onClick,
                ).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MorphingShapeBadge(
            shape = feature.badgeShape,
            pressedShape = PressedBadgeShape,
            color = colors.badge,
            progress = { press.value },
            modifier = Modifier.size(48.dp),
        ) {
            Icon(
                painter = painterResource(feature.iconRes),
                contentDescription = null,
                tint = colors.onBadge,
            )
        }
        Spacer(Modifier.width(12.dp))
        Column {
            Text(
                text = stringResource(feature.titleRes),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = colors.content,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = stringResource(feature.descriptionRes),
                style = MaterialTheme.typography.bodySmall,
                color = colors.content.copy(alpha = 0.75f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
