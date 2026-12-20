package net.waffelo.koboldpress.navigation

import androidx.compose.foundation.clickable
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import net.waffelo.koboldpress.R
import net.waffelo.koboldpress.ui.components.FeatureComingSoonScreen
import net.waffelo.koboldpress.ui.home.HomeAction
import net.waffelo.koboldpress.ui.home.HomeScreen
import net.waffelo.koboldpress.ui.home.HomeUiState
import net.waffelo.koboldpress.ui.jobs.LocalQueueLink
import net.waffelo.koboldpress.ui.jobs.QueueLink

/**
 * The app's navigation host. The back stack is saveable (it survives rotation and process death);
 * each entry gets its own saveable state and ViewModel store; system back and predictive back pop
 * the stack.
 *
 * @param homeState what the home screen shows.
 * @param printerContent the printer screen.
 * @param printContent the editor.
 * @param collageContent the collage screen.
 * @param labelContent the label form.
 * @param batchContent the batch print screen; it opens the queue when done.
 * @param protocolContent the protocol log.
 * @param queueContent the print queue.
 * @param historyContent the printed sheets.
 * @param sharePending photos from another app are waiting; asks where to put them.
 * @param onDropShare the user declined.
 */
@Composable
fun KoboldPressNavDisplay(
    homeState: HomeUiState,
    printerContent: @Composable (onBack: () -> Unit, onOpenLog: () -> Unit) -> Unit,
    protocolContent: @Composable (onBack: () -> Unit) -> Unit,
    printContent: @Composable (onBack: () -> Unit, onOpenPrinter: () -> Unit) -> Unit,
    collageContent: @Composable (onBack: () -> Unit, onOpenPrinter: () -> Unit, onOpenEditor: () -> Unit) -> Unit,
    labelContent: @Composable (onBack: () -> Unit, onOpenEditor: () -> Unit) -> Unit,
    batchContent: @Composable (onBack: () -> Unit, onOpenQueue: () -> Unit) -> Unit,
    queueContent: @Composable (onBack: () -> Unit) -> Unit,
    historyContent: @Composable (onBack: () -> Unit) -> Unit,
    modifier: Modifier = Modifier,
    sharePending: Boolean = false,
    onDropShare: () -> Unit = {},
) {
    val backStack = rememberNavBackStack(HomeRoute)
    val goBack: () -> Unit = { backStack.popUnlessRoot() }
    if (sharePending) SharedPhotosRouting(backStack, onDropShare)
    CompositionLocalProvider(LocalQueueLink provides backStack.queueLink(homeState.queued, homeState.saving)) {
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
                    entry<PrinterRoute> {
                        printerContent(goBack) {
                            if (backStack.lastOrNull() ==
                                PrinterRoute
                            ) {
                                backStack.add(ProtocolRoute)
                            }
                        }
                    }
                    entry<ProtocolRoute> { protocolContent(goBack) }
                    entry<PrintRoute> { printContent(goBack) { backStack.add(PrinterRoute) } }
                    entry<CollageRoute> {
                        collageContent(goBack, { backStack.add(PrinterRoute) }) {
                            // A double tap must not push the editor twice.
                            if (backStack.lastOrNull() == CollageRoute) backStack.add(PrintRoute)
                        }
                    }
                    entry<LabelRoute> {
                        labelContent(goBack) {
                            if (backStack.lastOrNull() == LabelRoute) backStack.add(PrintRoute)
                        }
                    }
                    entry<BatchRoute> {
                        batchContent(goBack) {
                            if (backStack.lastOrNull() == BatchRoute) {
                                backStack[backStack.lastIndex] = QueueRoute
                            }
                        }
                    }
                    entry<QueueRoute> { queueContent(goBack) }
                    entry<HistoryRoute> { historyContent(goBack) }
                    entry<ComingSoonRoute> { key -> FeatureComingSoonScreen(key.feature, onBack = goBack) }
                },
        )
    }
}

/** Photos from another app wait: the open screen that takes them is returned to, else the user chooses one. */
@Composable
private fun SharedPhotosRouting(
    backStack: NavBackStack<NavKey>,
    onDropShare: () -> Unit,
) {
    // The editor and the collage take the photos themselves. An open one is returned to, never replaced.
    val taker = backStack.lastOrNull { it == PrintRoute || it == CollageRoute || it == BatchRoute }
    if (taker == null) {
        ShareSheet(onDropShare) { backStack.add(it) }
    } else if (taker != backStack.last()) {
        LaunchedEffect(Unit) {
            while (backStack.last() != taker) backStack.removeAt(backStack.lastIndex)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ShareSheet(
    onDismiss: () -> Unit,
    onPick: (NavKey) -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        val choices =
            listOf(
                PrintRoute to R.string.feature_print_title,
                CollageRoute to R.string.feature_collage_title,
                BatchRoute to R.string.feature_batch_print_title,
            )
        choices.forEach { (route, name) ->
            ListItem(
                headlineContent = { Text(stringResource(name)) },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                modifier = Modifier.clickable { onPick(route) },
            )
        }
    }
}

/** For the print buttons, to say what is queued and lead there. */
private fun NavBackStack<NavKey>.queueLink(
    waiting: Int,
    saving: Boolean,
) = QueueLink(waiting, saving) {
    if (lastOrNull() != QueueRoute) add(QueueRoute)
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
                    Feature.LabelMaker -> LabelRoute
                    Feature.History -> HistoryRoute
                    Feature.BatchPrint -> BatchRoute
                    else -> ComingSoonRoute(action.feature)
                },
            )
        }

        HomeAction.OpenQueue -> {
            add(QueueRoute)
        }

        HomeAction.OpenPrinter -> {
            add(PrinterRoute)
        }
    }
}

private fun NavBackStack<NavKey>.popUnlessRoot() {
    if (size > 1) removeAt(lastIndex)
}
