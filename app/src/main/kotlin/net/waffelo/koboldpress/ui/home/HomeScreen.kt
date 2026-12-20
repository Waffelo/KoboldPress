package net.waffelo.koboldpress.ui.home

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumFlexibleTopAppBar
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import net.waffelo.koboldpress.R
import net.waffelo.koboldpress.navigation.Feature
import net.waffelo.koboldpress.protocol.PrintState
import net.waffelo.koboldpress.ui.jobs.QueueButton
import net.waffelo.koboldpress.ui.print.isRunning

/** Everything the home screen shows. Stateless: the caller owns it (Task 5 feeds the printer state). */
@Immutable
data class HomeUiState(
    val printer: PrinterChipState = PrinterChipState.NoPrinter,
    /** Sheets waiting in the queue. */
    val queued: Int = 0,
    /** The print that is running, or the last one. */
    val print: PrintState? = null,
    val saving: Boolean = false,
)

/** What the user can do on the home screen. */
sealed interface HomeAction {
    data class OpenFeature(
        val feature: Feature,
    ) : HomeAction

    data object OpenPrinter : HomeAction

    data object OpenQueue : HomeAction
}

private val ContentMaxWidth = 1040.dp
private val GridSpacing = 12.dp
private val EdgePadding = 16.dp
private val FabRing = 32.dp
private val FabSpace = 96.dp

/** Below this width (after dividing by the font scale) two mode cards side by side get too cramped. */
private val SingleColumnBelow = 300.dp

/** Shorter windows (landscape phones) get the medium app bar. */
private val CompactHeightBelow = 480.dp

/** From this width on, the four modes sit in one row. */
private val FourColumnsFrom = 840.dp

/** Delay between the cards' staggered entrance, in milliseconds. */
private const val ENTRANCE_STAGGER_MS = 45L
private const val PERCENT = 100f
private val EntranceOffset = 32.dp

/**
 * How many grid columns fit: 2×2 mode cards on a phone, one row of four on wide windows,
 * and a single column when a large font scale would squeeze two cards side by side.
 */
internal fun homeColumns(
    width: Dp,
    fontScale: Float,
): Int =
    when {
        width / fontScale.coerceAtLeast(1f) < SingleColumnBelow -> 1
        width >= FourColumnsFrom -> Feature.modes.size
        else -> 2
    }

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun HomeScreen(
    state: HomeUiState,
    onAction: (HomeAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val columns = homeColumns(maxWidth, LocalDensity.current.fontScale)
        val compactHeight = maxHeight < CompactHeightBelow
        val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
        Scaffold(
            modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
            topBar = {
                HomeTopBar(
                    printer = state.printer,
                    onOpenPrinter = { onAction(HomeAction.OpenPrinter) },
                    compact = compactHeight,
                    scrollBehavior = scrollBehavior,
                )
            },
            floatingActionButton = {
                if (state.print.isRunning()) PrintingButton(state.print) { onAction(HomeAction.OpenQueue) }
            },
        ) { innerPadding ->
            // Scaffold ignores Box parent data, so centre the width-capped grid in its own Box.
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(columns),
                    modifier =
                        Modifier
                            .widthIn(max = ContentMaxWidth)
                            .fillMaxSize()
                            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
                    contentPadding =
                        PaddingValues(
                            start = EdgePadding,
                            end = EdgePadding,
                            top = innerPadding.calculateTopPadding() + 8.dp,
                            // Room to scroll the last cards out from under the progress button.
                            bottom =
                                innerPadding.calculateBottomPadding() +
                                    if (state.print.isRunning()) FabSpace else 24.dp,
                        ),
                    horizontalArrangement = Arrangement.spacedBy(GridSpacing),
                    verticalArrangement = Arrangement.spacedBy(GridSpacing),
                ) {
                    homeContent(columns, state, onAction)
                }
            }
        }
    }
}

/** How far the running print is, and the way to the queue. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PrintingButton(
    print: PrintState?,
    onClick: () -> Unit,
) {
    val label = stringResource(R.string.print_printing)
    val fraction =
        when (print) {
            is PrintState.Sending -> print.sentBytes.toFloat() / print.totalBytes
            is PrintState.Printing -> print.percent / PERCENT
            else -> null
        }
    FloatingActionButton(onClick = onClick, modifier = Modifier.semantics { contentDescription = label }) {
        if (fraction == null) {
            CircularWavyProgressIndicator(Modifier.size(FabRing))
        } else {
            CircularWavyProgressIndicator(progress = { fraction }, modifier = Modifier.size(FabRing))
        }
    }
}

/**
 * The hero: app name, a friendly subtitle and the printer chip. On short windows (landscape
 * phones) the medium variant leaves room for the cards; both collapse as the grid scrolls.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun HomeTopBar(
    printer: PrinterChipState,
    onOpenPrinter: () -> Unit,
    compact: Boolean,
    scrollBehavior: TopAppBarScrollBehavior,
) {
    val title: @Composable () -> Unit = {
        Text(text = stringResource(R.string.app_name), fontWeight = FontWeight.Bold)
    }
    val subtitle: @Composable () -> Unit = { Text(stringResource(R.string.home_subtitle)) }
    val actions: @Composable RowScope.() -> Unit = {
        PrinterStatusChip(
            state = printer,
            onClick = onOpenPrinter,
            modifier = Modifier.padding(end = 12.dp),
        )
    }
    if (compact) {
        MediumFlexibleTopAppBar(
            title = title,
            subtitle = subtitle,
            actions = actions,
            scrollBehavior = scrollBehavior,
        )
    } else {
        LargeFlexibleTopAppBar(
            title = title,
            subtitle = subtitle,
            actions = actions,
            scrollBehavior = scrollBehavior,
        )
    }
}

private fun LazyGridScope.homeContent(
    columns: Int,
    state: HomeUiState,
    onAction: (HomeAction) -> Unit,
) {
    item(key = "queue", span = { GridItemSpan(maxLineSpan) }) {
        // The item stays while empty: one inserted above the first visible item would be scrolled out of view.
        if (state.queued > 0 || state.saving) {
            QueueButton(state.queued, { onAction(HomeAction.OpenQueue) }, Modifier.fillMaxWidth(), state.saving)
        }
    }
    sectionHeader(R.string.home_section_create)
    itemsIndexed(Feature.modes, key = { _, feature -> feature.name }) { index, feature ->
        ModeCard(
            feature = feature,
            onClick = { onAction(HomeAction.OpenFeature(feature)) },
            modifier = Modifier.fillMaxWidth().entrance(rememberEntranceProgress(index), entranceOffsetPx()),
        )
    }
    sectionHeader(R.string.home_section_more, topSpacing = 12.dp)
    val toolSpan = if (columns >= 2) columns / 2 else 1
    itemsIndexed(
        Feature.tools,
        key = { _, feature -> feature.name },
        span = { _, _ -> GridItemSpan(toolSpan) },
    ) { index, feature ->
        ToolCard(
            feature = feature,
            onClick = { onAction(HomeAction.OpenFeature(feature)) },
            modifier =
                Modifier
                    .fillMaxWidth()
                    .entrance(rememberEntranceProgress(Feature.modes.size + index), entranceOffsetPx()),
        )
    }
}

private fun LazyGridScope.sectionHeader(
    title: Int,
    topSpacing: Dp = 0.dp,
) {
    item(key = "header-$title", span = { GridItemSpan(maxLineSpan) }) {
        Text(
            text = stringResource(title),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier =
                Modifier
                    .padding(start = 4.dp, top = topSpacing, bottom = 2.dp)
                    .semantics { heading() },
        )
    }
}

/**
 * Cards rise and fade in one after another the first time the home screen appears. The flag is
 * saveable, so coming back from another screen (or rotating) doesn't replay it.
 */
@Composable
private fun rememberEntranceProgress(index: Int): Animatable<Float, *> {
    var played by rememberSaveable { mutableStateOf(false) }
    val progress = remember { Animatable(if (played) 1f else 0f) }
    val spec = MaterialTheme.motionScheme.slowSpatialSpec<Float>()
    LaunchedEffect(Unit) {
        if (!played) {
            delay(index * ENTRANCE_STAGGER_MS)
            progress.animateTo(1f, spec)
            played = true
        }
    }
    return progress
}

/** Applies [rememberEntranceProgress] in the layer block, so the entrance never recomposes. */
private fun Modifier.entrance(
    progress: Animatable<Float, *>,
    offsetPx: Float,
): Modifier =
    graphicsLayer {
        val p = progress.value
        alpha = p.coerceIn(0f, 1f)
        translationY = (1f - p) * offsetPx
    }

@Composable
private fun entranceOffsetPx(): Float = with(LocalDensity.current) { EntranceOffset.toPx() }
