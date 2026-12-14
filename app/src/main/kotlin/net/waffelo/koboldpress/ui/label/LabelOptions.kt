package net.waffelo.koboldpress.ui.label

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.serialization.json.Json
import net.waffelo.koboldpress.R
import net.waffelo.koboldpress.document.editor.TextStyle
import net.waffelo.koboldpress.document.label.CodeSize
import net.waffelo.koboldpress.document.label.LabelLook
import net.waffelo.koboldpress.document.label.TextPlace

private val PLACES =
    listOf(
        null to R.string.label_place_auto,
        TextPlace.Above to R.string.label_place_above,
        TextPlace.Below to R.string.label_place_below,
        TextPlace.Left to R.string.label_place_left,
        TextPlace.Right to R.string.label_place_right,
    )

private val SIZES =
    listOf(
        CodeSize.Small to R.string.label_size_small,
        CodeSize.Medium to R.string.label_size_medium,
        CodeSize.Large to R.string.label_size_large,
    )

internal val LookSaver =
    listSaver<LabelLook, String>(
        save = { listOf(Json.encodeToString(it.style), it.place?.name.orEmpty(), it.codeSize.name) },
        restore = { saved ->
            LabelLook(
                Json.decodeFromString<TextStyle>(saved[0]),
                TextPlace.entries.firstOrNull { it.name == saved[1] },
                CodeSize.valueOf(saved[2]),
            )
        },
    )

/** What applies to every label: the look of the text, where it goes and how big the code is. */
@Composable
internal fun LookOptions(
    look: LabelLook,
    onChange: (LabelLook) -> Unit,
    onStyle: () -> Unit,
) {
    OutlinedButton(onClick = onStyle) { Text(stringResource(R.string.label_text_style)) }
    Text(stringResource(R.string.label_text_place))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PLACES.forEach { (place, label) ->
            FilterChip(
                selected = look.place == place,
                onClick = { onChange(look.copy(place = place)) },
                label = { Text(stringResource(label)) },
            )
        }
    }
    Text(stringResource(R.string.label_code_size))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SIZES.forEach { (size, label) ->
            FilterChip(
                selected = look.codeSize == size,
                onClick = { onChange(look.copy(codeSize = size)) },
                label = { Text(stringResource(label)) },
            )
        }
    }
}
