package net.waffelo.koboldpress.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

// Fallback palette (used when dynamic color is unavailable), seed #E8902A (warm kobold amber).
// Derived by hand following the Material 3 tonal-palette scheme: primary from the seed's hue
// at tone 40 (light) / 80 (dark), secondary a desaturated brown-amber, tertiary an olive-green
// shifted ~60 degrees, neutrals tinted toward the same hue at very low chroma, error is the
// standard M3 red. Not an exact HCT computation; tones were chosen for accessible contrast
// (on-colors against their containers are >= 4.5:1).

private val Primary40 = Color(0xFF8B5000)
private val OnPrimary40 = Color(0xFFFFFFFF)
private val PrimaryContainer90 = Color(0xFFFFDCBD)
private val OnPrimaryContainer10 = Color(0xFF2C1600)
private val Secondary40 = Color(0xFF745944)
private val SecondaryContainer90 = Color(0xFFFFDCC2)
private val OnSecondaryContainer10 = Color(0xFF2A1708)
private val Tertiary40 = Color(0xFF5E6219)
private val TertiaryContainer90 = Color(0xFFE3E892)
private val OnTertiaryContainer10 = Color(0xFF1B1D00)
private val Neutral99 = Color(0xFFFFFBFF)
private val Neutral10 = Color(0xFF201B16)
private val NeutralVariant90 = Color(0xFFF2DFD1)
private val NeutralVariant30 = Color(0xFF51453A)
private val NeutralVariant50 = Color(0xFF84746A)
private val NeutralVariant80 = Color(0xFFD5C3B5)
private val Error40 = Color(0xFFBA1A1A)
private val ErrorContainer90 = Color(0xFFFFDAD6)
private val OnErrorContainer10 = Color(0xFF410002)

private val Primary80 = Color(0xFFFFB86B)
private val OnPrimary20 = Color(0xFF4A2800)
private val PrimaryContainer30 = Color(0xFF6A3C00)
private val OnPrimaryContainer90 = Color(0xFFFFDCBD)
private val Secondary80 = Color(0xFFE4BFA5)
private val OnSecondary20 = Color(0xFF422B19)
private val SecondaryContainer30 = Color(0xFF5B4130)
private val Tertiary80 = Color(0xFFC7CC79)
private val OnTertiary20 = Color(0xFF30320A)
private val TertiaryContainer30 = Color(0xFF464A02)
private val Neutral6 = Color(0xFF17130E)
private val Neutral90 = Color(0xFFECE1D9)
private val Error80 = Color(0xFFFFB4AB)
private val OnError20 = Color(0xFF690005)
private val ErrorContainer30 = Color(0xFF93000A)

val KoboldLightColorScheme =
    lightColorScheme(
        primary = Primary40,
        onPrimary = OnPrimary40,
        primaryContainer = PrimaryContainer90,
        onPrimaryContainer = OnPrimaryContainer10,
        secondary = Secondary40,
        onSecondary = Color.White,
        secondaryContainer = SecondaryContainer90,
        onSecondaryContainer = OnSecondaryContainer10,
        tertiary = Tertiary40,
        onTertiary = Color.White,
        tertiaryContainer = TertiaryContainer90,
        onTertiaryContainer = OnTertiaryContainer10,
        error = Error40,
        onError = Color.White,
        errorContainer = ErrorContainer90,
        onErrorContainer = OnErrorContainer10,
        background = Neutral99,
        onBackground = Neutral10,
        surface = Neutral99,
        onSurface = Neutral10,
        surfaceVariant = NeutralVariant90,
        onSurfaceVariant = NeutralVariant30,
        outline = NeutralVariant50,
        outlineVariant = NeutralVariant80,
    )

val KoboldDarkColorScheme =
    darkColorScheme(
        primary = Primary80,
        onPrimary = OnPrimary20,
        primaryContainer = PrimaryContainer30,
        onPrimaryContainer = OnPrimaryContainer90,
        secondary = Secondary80,
        onSecondary = OnSecondary20,
        secondaryContainer = SecondaryContainer30,
        onSecondaryContainer = SecondaryContainer90,
        tertiary = Tertiary80,
        onTertiary = OnTertiary20,
        tertiaryContainer = TertiaryContainer30,
        onTertiaryContainer = TertiaryContainer90,
        error = Error80,
        onError = OnError20,
        errorContainer = ErrorContainer30,
        onErrorContainer = ErrorContainer90,
        background = Neutral6,
        onBackground = Neutral90,
        surface = Neutral6,
        onSurface = Neutral90,
        surfaceVariant = NeutralVariant30,
        onSurfaceVariant = NeutralVariant80,
        outline = NeutralVariant50,
        outlineVariant = NeutralVariant30,
    )
