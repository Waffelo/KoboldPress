package net.waffelo.koboldpress.navigation

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import net.waffelo.koboldpress.ui.components.FeatureComingSoonScreen
import net.waffelo.koboldpress.ui.home.HomeAction
import net.waffelo.koboldpress.ui.home.HomeScreen
import net.waffelo.koboldpress.ui.home.HomeUiState

/**
 * The app's navigation host. The back stack is saveable (it survives rotation and process death);
 * each entry gets its own saveable state and ViewModel store; system back and predictive back pop
 * the stack.
 *
 * @param homeState what the home screen shows.
 * @param printerContent the printer screen.
 * @param printContent the editor.
 * @param collageContent the collage screen.
 */
@Composable
fun KoboldPressNavDisplay(
    homeState: HomeUiState,
    printerContent: @Composable (onBack: () -> Unit) -> Unit,
    printContent: @Composable (onBack: () -> Unit, onOpenPrinter: () -> Unit) -> Unit,
    collageContent: @Composable (onBack: () -> Unit, onOpenPrinter: () -> Unit, onOpenEditor: () -> Unit) -> Unit,
    modifier: Modifier = Modifier,
) {
    val backStack = rememberNavBackStack(HomeRoute)
    val goBack: () -> Unit = { backStack.popUnlessRoot() }
    NavDisplay(
        backStack = backStack,
        modifier = modifier,
        onBack = goBack,
        entryDecorators =
            listOf(
                rememberSaveableStateHolderNavEntryDecorator(),
                rememberViewModelStoreNavEntryDecorator(),
            ),
        entryProvider =
            entryProvider {
                entry<HomeRoute> {
                    HomeScreen(
                        state = homeState,
                        onAction = { action -> backStack.navigateFromHome(action) },
                    )
                }
                entry<PrinterRoute> { printerContent(goBack) }
                entry<PrintRoute> { printContent(goBack) { backStack.add(PrinterRoute) } }
                entry<CollageRoute> {
                    collageContent(goBack, { backStack.add(PrinterRoute) }) {
                        // A double tap must not push the editor twice.
                        if (backStack.lastOrNull() == CollageRoute) backStack.add(PrintRoute)
                    }
                }
                entry<ComingSoonRoute> { key -> FeatureComingSoonScreen(key.feature, onBack = goBack) }
            },
    )
}

/** Navigates only while Home is on top, so a quick double tap can't push the same screen twice. */
private fun NavBackStack<NavKey>.navigateFromHome(action: HomeAction) {
    if (lastOrNull() != HomeRoute) return
    when (action) {
        is HomeAction.OpenFeature -> {
            add(
                when (action.feature) {
                    Feature.Print -> PrintRoute
                    Feature.Collage -> CollageRoute
                    else -> ComingSoonRoute(action.feature)
                },
            )
        }

        HomeAction.OpenPrinter -> {
            add(PrinterRoute)
        }
    }
}

private fun NavBackStack<NavKey>.popUnlessRoot() {
    if (size > 1) removeAt(lastIndex)
}
