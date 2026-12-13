package net.waffelo.koboldpress.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.RoundedPolygon
import net.waffelo.koboldpress.R
import net.waffelo.koboldpress.navigation.Feature

/** How far the badge swings in when the screen opens, in degrees. */
private const val BADGE_ENTRANCE_ROTATION = -45f
private const val BADGE_ENTRANCE_SCALE = 0.4f

/**
 * A friendly placeholder for screens that aren't built yet: a big shape badge that springs in,
 * the screen's title and a short note, plus back navigation (system back and predictive back
 * are handled by the navigation host).
 */
@Composable
fun ComingSoonScreen(
    title: String,
    body: String,
    icon: Painter,
    shape: RoundedPolygon,
    colors: FeatureColors,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier,
        topBar = { BackTopBar(onBack) },
    ) { innerPadding ->
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(innerPadding)
                    .padding(horizontal = 32.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            SpringInBadge(shape = shape, color = colors.badge) {
                Icon(
                    painter = icon,
                    contentDescription = null,
                    tint = colors.onBadge,
                    modifier = Modifier.size(56.dp),
                )
            }
            Spacer(Modifier.height(32.dp))
            ComingSoonPill(colors)
            Spacer(Modifier.height(16.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { heading() },
            )
            Spacer(Modifier.height(12.dp))
            Text(
                text = body,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = 420.dp),
            )
            Spacer(Modifier.height(32.dp))
            Button(
                onClick = onBack,
                contentPadding = ButtonDefaults.MediumContentPadding,
            ) {
                Text(stringResource(R.string.action_back_home))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BackTopBar(onBack: () -> Unit) {
    TopAppBar(
        title = {},
        navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(
                    painter = painterResource(R.drawable.ic_arrow_back),
                    contentDescription = stringResource(R.string.action_back),
                )
            }
        },
    )
}

@Composable
private fun ComingSoonPill(colors: FeatureColors) {
    Surface(
        shape = CircleShape,
        color = colors.container,
        contentColor = colors.content,
    ) {
        Text(
            text = stringResource(R.string.coming_soon_label),
            style = MaterialTheme.typography.labelLarge,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SpringInBadge(
    shape: RoundedPolygon,
    color: Color,
    content: @Composable () -> Unit,
) {
    // Saveable, so rotating or returning to this screen doesn't replay the entrance.
    var played by rememberSaveable { mutableStateOf(false) }
    val entrance = remember { Animatable(if (played) 1f else 0f) }
    val spec = MaterialTheme.motionScheme.slowSpatialSpec<Float>()
    LaunchedEffect(Unit) {
        if (!played) {
            entrance.animateTo(1f, spec)
            played = true
        }
    }
    MorphingShapeBadge(
        shape = shape,
        pressedShape = shape,
        color = color,
        progress = { 0f },
        modifier =
            Modifier
                .size(160.dp)
                .graphicsLayer {
                    val p = entrance.value
                    val scale = BADGE_ENTRANCE_SCALE + (1f - BADGE_ENTRANCE_SCALE) * p
                    scaleX = scale
                    scaleY = scale
                    rotationZ = BADGE_ENTRANCE_ROTATION * (1f - p)
                    alpha = p.coerceIn(0f, 1f)
                },
        content = content,
    )
}

/** The placeholder for a [Feature] that arrives in a later update. */
@Composable
fun FeatureComingSoonScreen(
    feature: Feature,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ComingSoonScreen(
        title = stringResource(feature.titleRes),
        body = stringResource(R.string.coming_soon_body),
        icon = painterResource(feature.iconRes),
        shape = feature.badgeShape,
        colors = feature.colors,
        onBack = onBack,
        modifier = modifier,
    )
}
