package net.waffelo.koboldpress.ui.home

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import net.waffelo.koboldpress.R

private const val BATTERY_FULL = 90
private const val BATTERY_HIGH = 60
private const val BATTERY_MID = 35
private const val BATTERY_LOW = 15

@DrawableRes
private fun batteryIcon(
    percent: Int,
    charging: Boolean,
): Int =
    when {
        charging -> R.drawable.ic_battery_charging_full
        percent >= BATTERY_FULL -> R.drawable.ic_battery_full
        percent >= BATTERY_HIGH -> R.drawable.ic_battery_5_bar
        percent >= BATTERY_MID -> R.drawable.ic_battery_3_bar
        percent >= BATTERY_LOW -> R.drawable.ic_battery_1_bar
        else -> R.drawable.ic_battery_alert
    }

@Composable
private fun PrinterChipState.description(): String =
    when (this) {
        PrinterChipState.NoPrinter -> {
            stringResource(R.string.printer_chip_cd_none)
        }

        is PrinterChipState.Disconnected -> {
            stringResource(R.string.printer_chip_cd_disconnected, name)
        }

        is PrinterChipState.Connecting -> {
            stringResource(R.string.printer_chip_cd_connecting, name)
        }

        is PrinterChipState.Connected -> {
            if (charging) {
                stringResource(R.string.printer_chip_cd_connected_charging, name, batteryPercent)
            } else {
                stringResource(R.string.printer_chip_cd_connected, name, batteryPercent)
            }
        }

        is PrinterChipState.Error -> {
            stringResource(R.string.printer_chip_cd_error, name, message)
        }
    }

/**
 * The pill in the home app bar that shows printer connection and battery at a glance.
 * Its colour and content animate between states with the theme's expressive motion.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PrinterStatusChip(
    state: PrinterChipState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme
    val (targetContainer, targetContent) =
        when (state) {
            PrinterChipState.NoPrinter -> scheme.primary to scheme.onPrimary
            is PrinterChipState.Disconnected -> scheme.surfaceContainerHighest to scheme.onSurfaceVariant
            is PrinterChipState.Connecting -> scheme.secondaryContainer to scheme.onSecondaryContainer
            is PrinterChipState.Connected -> scheme.primaryContainer to scheme.onPrimaryContainer
            is PrinterChipState.Error -> scheme.errorContainer to scheme.onErrorContainer
        }
    val container by animateColorAsState(targetContainer, motion.defaultEffectsSpec(), label = "chipContainer")
    val content by animateColorAsState(targetContent, motion.defaultEffectsSpec(), label = "chipContent")
    val description = state.description()
    val openLabel = stringResource(R.string.printer_chip_open)
    Surface(
        onClick = onClick,
        modifier =
            modifier
                .heightIn(min = 48.dp)
                .widthIn(max = 220.dp)
                .clearAndSetSemantics {
                    contentDescription = description
                    role = Role.Button
                    onClick(label = openLabel) {
                        onClick()
                        true
                    }
                },
        shape = CircleShape,
        color = container,
        contentColor = content,
    ) {
        AnimatedContent(
            targetState = state,
            contentKey = { it::class },
            transitionSpec = {
                (fadeIn(motion.defaultEffectsSpec()) + scaleIn(motion.defaultSpatialSpec(), initialScale = 0.9f))
                    .togetherWith(fadeOut(motion.fastEffectsSpec()))
                    .using(SizeTransform(clip = false) { _, _ -> motion.defaultSpatialSpec() })
            },
            contentAlignment = Alignment.Center,
            label = "chipContent",
        ) { target ->
            ChipContent(target, content)
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ChipContent(
    state: PrinterChipState,
    contentColor: Color,
) {
    Row(
        modifier = Modifier.padding(start = 12.dp, end = 16.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when (state) {
            is PrinterChipState.Connecting -> {
                LoadingIndicator(modifier = Modifier.size(24.dp), color = contentColor)
            }

            else -> {
                val icon =
                    when (state) {
                        PrinterChipState.NoPrinter -> R.drawable.ic_add
                        is PrinterChipState.Disconnected -> R.drawable.ic_bluetooth_disabled
                        is PrinterChipState.Connected -> batteryIcon(state.batteryPercent, state.charging)
                        is PrinterChipState.Error -> R.drawable.ic_error
                        is PrinterChipState.Connecting -> R.drawable.ic_bluetooth_searching
                    }
                Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(20.dp))
            }
        }
        Spacer(Modifier.size(8.dp))
        // Battery comes first so a long printer name is what gets ellipsised, never the level.
        val label = state.label()
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun PrinterChipState.label(): String =
    when (this) {
        PrinterChipState.NoPrinter -> {
            stringResource(R.string.printer_chip_add)
        }

        is PrinterChipState.Disconnected -> {
            lastBatteryPercent?.let { stringResource(R.string.printer_chip_connected, name, it) } ?: name
        }

        is PrinterChipState.Connecting -> {
            stringResource(R.string.printer_chip_connecting)
        }

        is PrinterChipState.Connected -> {
            stringResource(R.string.printer_chip_connected, name, batteryPercent)
        }

        is PrinterChipState.Error -> {
            stringResource(R.string.printer_chip_error, name)
        }
    }
