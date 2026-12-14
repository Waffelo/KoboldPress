package net.waffelo.koboldpress.ui.editor

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import net.waffelo.koboldpress.R
import net.waffelo.koboldpress.document.editor.ImageLayer
import net.waffelo.koboldpress.document.editor.Layer

// Short of 45, where the nearest quarter turn would be ambiguous.
private const val MAX_STRAIGHTEN = 44f
private const val QUARTER = 90f

private val RATIOS =
    listOf(
        null to R.string.editor_ratio_free,
        1f to R.string.editor_ratio_square,
        2f / 3f to R.string.editor_ratio_2_3,
        3f / 2f to R.string.editor_ratio_3_2,
        4f / 3f to R.string.editor_ratio_4_3,
    )

@Composable
private fun ScrollingRow(content: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) { content() }
}

/** What can be done with the selected photo. */
@Composable
internal fun LayerActions(
    layer: Layer,
    state: EditorUiState,
    viewModel: EditorViewModel,
    onAdjust: () -> Unit,
    onEditText: () -> Unit,
) {
    val id = layer.id
    ScrollingRow {
        val free = !layer.locked && !state.printing

        @Composable
        fun action(
            label: Int,
            enabled: Boolean = free,
            onClick: () -> Unit,
        ) = TextButton(onClick = onClick, enabled = enabled) { Text(stringResource(label)) }

        val photo = layer is ImageLayer
        if (photo) {
            action(R.string.editor_crop) { viewModel.startCrop() }
            action(R.string.editor_adjust, onClick = onAdjust)
        } else {
            action(R.string.editor_edit_text, onClick = onEditText)
        }
        action(R.string.editor_rotate_left) { viewModel.edit { it.rotate90(id, clockwise = false) } }
        action(R.string.editor_rotate_right) { viewModel.edit { it.rotate90(id, clockwise = true) } }
        if (photo) {
            action(R.string.editor_flip_horizontal) { viewModel.edit { it.flip(id, horizontal = true) } }
            action(R.string.editor_flip_vertical) { viewModel.edit { it.flip(id, horizontal = false) } }
            action(R.string.print_fill) { viewModel.edit { it.fit(id, fill = true) } }
            action(R.string.print_fit) { viewModel.edit { it.fit(id, fill = false) } }
            FilterChip(
                selected = state.keepAspect,
                onClick = viewModel::toggleKeepAspect,
                label = { Text(stringResource(R.string.editor_keep_aspect)) },
            )
        }
        action(R.string.editor_duplicate, !state.printing) { viewModel.edit { it.duplicate(id) } }
        action(if (layer.locked) R.string.editor_unlock else R.string.editor_lock, !state.printing) {
            viewModel.edit { it.setLocked(id, !layer.locked) }
        }
        action(R.string.editor_delete) { viewModel.edit { it.delete(id) } }
    }
}

@Composable
internal fun CropActions(
    draft: CropDraft,
    viewModel: EditorViewModel,
) {
    ScrollingRow {
        RATIOS.forEach { (ratio, label) ->
            FilterChip(
                selected = draft.ratio == ratio,
                onClick = { viewModel.setCropRatio(ratio) },
                label = { Text(stringResource(label)) },
            )
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = viewModel::cancelCrop) { Text(stringResource(R.string.editor_cancel)) }
        Button(onClick = viewModel::applyCrop) { Text(stringResource(R.string.editor_done)) }
    }
}

@Composable
internal fun AdjustPanel(
    layer: ImageLayer,
    viewModel: EditorViewModel,
    onClose: () -> Unit,
) {
    val adjust = layer.adjustments
    val rotation = layer.transform.rotation
    val straighten = rotation - Math.round(rotation / QUARTER) * QUARTER
    Column(Modifier.padding(horizontal = 16.dp)) {
        AdjustSlider(R.string.editor_brightness, adjust.brightness, 1f, viewModel) {
            viewModel.adjust(adjust.copy(brightness = it))
        }
        AdjustSlider(R.string.editor_contrast, adjust.contrast, 1f, viewModel) {
            viewModel.adjust(adjust.copy(contrast = it))
        }
        AdjustSlider(R.string.editor_saturation, adjust.saturation, 1f, viewModel) {
            viewModel.adjust(adjust.copy(saturation = it))
        }
        AdjustSlider(R.string.editor_straighten, straighten, MAX_STRAIGHTEN, viewModel, viewModel::straighten)
        TextButton(onClick = onClose, modifier = Modifier.align(Alignment.End)) {
            Text(stringResource(R.string.editor_done))
        }
    }
}

@Composable
private fun AdjustSlider(
    label: Int,
    value: Float,
    range: Float,
    viewModel: EditorViewModel,
    onChange: (Float) -> Unit,
) {
    val name = stringResource(label)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(name, Modifier.width(104.dp))
        Slider(
            value = value,
            onValueChange = onChange,
            onValueChangeFinished = viewModel::endGesture,
            valueRange = -range..range,
            modifier = Modifier.semantics { contentDescription = name },
        )
    }
}
