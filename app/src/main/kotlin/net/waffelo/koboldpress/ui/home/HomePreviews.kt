package net.waffelo.koboldpress.ui.home

import android.content.res.Configuration.UI_MODE_NIGHT_YES
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import net.waffelo.koboldpress.navigation.Feature
import net.waffelo.koboldpress.ui.components.FeatureComingSoonScreen
import net.waffelo.koboldpress.ui.theme.KoboldPressTheme

// Previews use the fallback palette so they look the same on every machine.

@Preview(name = "Home · light", widthDp = 412, heightDp = 915, showSystemUi = true)
@Preview(name = "Home · dark", widthDp = 412, heightDp = 915, showSystemUi = true, uiMode = UI_MODE_NIGHT_YES)
@Composable
private fun HomeScreenPreview() {
    KoboldPressTheme(dynamicColor = false) {
        HomeScreen(
            state = HomeUiState(PrinterChipState.Connected("Zoemini 2", batteryPercent = 82, charging = false)),
            onAction = {},
        )
    }
}

@Preview(name = "Home · large font", widthDp = 412, heightDp = 915, fontScale = 2f)
@Composable
private fun HomeScreenLargeFontPreview() {
    KoboldPressTheme(dynamicColor = false) {
        HomeScreen(state = HomeUiState(), onAction = {})
    }
}

@Preview(name = "Home · landscape", widthDp = 915, heightDp = 412, uiMode = UI_MODE_NIGHT_YES)
@Composable
private fun HomeScreenLandscapePreview() {
    KoboldPressTheme(dynamicColor = false) {
        HomeScreen(state = HomeUiState(PrinterChipState.Connecting("Zoemini 2")), onAction = {})
    }
}

@Preview(name = "Home · wide 1280 dp", widthDp = 1280, heightDp = 800)
@Composable
private fun HomeScreenWidePreview() {
    KoboldPressTheme(darkTheme = false, dynamicColor = false) {
        HomeScreen(state = HomeUiState(PrinterChipState.Error("Zoemini 2", "Cover open")), onAction = {})
    }
}

private val chipStates =
    listOf(
        PrinterChipState.NoPrinter,
        PrinterChipState.Disconnected("Zoemini 2"),
        PrinterChipState.Connecting("Zoemini 2"),
        PrinterChipState.Connected("Zoemini 2", batteryPercent = 82, charging = false),
        PrinterChipState.Connected("Zoemini 2", batteryPercent = 40, charging = true),
        PrinterChipState.Connected("A printer with a very long nickname", batteryPercent = 9, charging = false),
        PrinterChipState.Error("Zoemini 2", "Cover open"),
    )

@Composable
private fun ChipGallery() {
    Surface(color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            chipStates.forEach { PrinterStatusChip(state = it, onClick = {}) }
        }
    }
}

@Preview(name = "Chip states · light")
@Composable
private fun PrinterStatusChipLightPreview() {
    KoboldPressTheme(darkTheme = false, dynamicColor = false) { ChipGallery() }
}

@Preview(name = "Chip states · dark", uiMode = UI_MODE_NIGHT_YES)
@Composable
private fun PrinterStatusChipDarkPreview() {
    KoboldPressTheme(darkTheme = true, dynamicColor = false) { ChipGallery() }
}

@Preview(name = "Mode cards · light", widthDp = 412)
@Preview(name = "Mode cards · dark", widthDp = 412, uiMode = UI_MODE_NIGHT_YES)
@Composable
private fun ModeCardPreview() {
    KoboldPressTheme(dynamicColor = false) {
        Surface(color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                ModeCard(feature = Feature.RoundSticker, onClick = {})
                ToolCard(feature = Feature.History, onClick = {})
            }
        }
    }
}

@Preview(name = "Coming soon · light", widthDp = 412, heightDp = 915)
@Preview(name = "Coming soon · dark", widthDp = 412, heightDp = 915, uiMode = UI_MODE_NIGHT_YES)
@Composable
private fun ComingSoonPreview() {
    KoboldPressTheme(dynamicColor = false) {
        FeatureComingSoonScreen(feature = Feature.LabelMaker, onBack = {})
    }
}
