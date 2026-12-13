package net.waffelo.koboldpress

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import net.waffelo.koboldpress.navigation.KoboldPressNavDisplay
import net.waffelo.koboldpress.ui.home.HomeUiState
import net.waffelo.koboldpress.ui.theme.KoboldPressTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            KoboldPressTheme {
                // Task 5 replaces the default state with the live printer state.
                KoboldPressNavDisplay(homeState = HomeUiState())
            }
        }
    }
}
