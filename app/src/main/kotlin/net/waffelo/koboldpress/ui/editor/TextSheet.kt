package net.waffelo.koboldpress.ui.editor

import android.graphics.Bitmap
import android.graphics.Typeface
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import net.waffelo.koboldpress.R
import net.waffelo.koboldpress.document.editor.Document
import net.waffelo.koboldpress.document.editor.TextAlignment
import net.waffelo.koboldpress.document.editor.TextStyle
import net.waffelo.koboldpress.render.Fonts
import net.waffelo.koboldpress.ui.components.PagePreview

private val BUNDLED =
    listOf(
        "NotoSans" to "Noto Sans",
        "NotoSerif" to "Noto Serif",
        "NotoSansMono" to "Noto Sans Mono",
        "Comfortaa" to "Comfortaa",
        "Rubik" to "Rubik",
        "Caveat" to "Caveat",
        "PressStart2P" to "Press Start 2P",
        "Montserrat" to "Montserrat",
        "Oswald" to "Oswald",
        "PlayfairDisplay" to "Playfair Display",
        "Unbounded" to "Unbounded",
        "Pangolin" to "Pangolin",
        "Lobster" to "Lobster",
        "Pacifico" to "Pacifico",
        "MarckScript" to "Marck Script",
        "AmaticSC" to "Amatic SC",
        "RussoOne" to "Russo One",
        "RuslanDisplay" to "Ruslan Display",
    )

private val PREVIEW_HEIGHT = 240.dp
private val TYPING_HEIGHT = 120.dp

private val ALIGNMENTS =
    listOf(
        TextAlignment.Left to R.string.text_align_left,
        TextAlignment.Center to R.string.text_align_center,
        TextAlignment.Right to R.string.text_align_right,
    )

private val StyleSaver =
    Saver<TextStyle, String>(save = { Json.encodeToString(it) }, restore = { Json.decodeFromString<TextStyle>(it) })

/** Words and look of one text layer. Done applies them as one undo step. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun TextSheet(
    initial: TextStyle,
    typefaceOf: (String) -> Typeface,
    bitmapOf: (String) -> Bitmap,
    /** The page as it would look with a style. */
    preview: (TextStyle) -> Document,
    onDone: (TextStyle) -> Unit,
    onDismiss: () -> Unit,
    /** False to change only the look, of texts written elsewhere. */
    editText: Boolean = true,
) {
    var style by rememberSaveable(stateSaver = StyleSaver) { mutableStateOf(initial) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        // Above the scrolling part, so that it stays in sight while colours are picked.
        val page = remember(style) { preview(style) }
        PagePreview(
            page,
            typefaceOf,
            bitmapOf,
            Modifier
                .height(
                    if (WindowInsets.isImeVisible) TYPING_HEIGHT else PREVIEW_HEIGHT,
                ).align(Alignment.CenterHorizontally),
            smooth = !editText,
        )
        Column(
            Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (editText) TextInput(style, typefaceOf) { style = it }
            FontChoice(style.font, typefaceOf) { style = style.copy(font = it) }
            Text(stringResource(R.string.text_color))
            ColorRow(style.color) { style = style.copy(color = it) }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.text_outline))
                FilterChip(
                    selected = style.outline == null,
                    onClick = { style = style.copy(outline = null) },
                    label = { Text(stringResource(R.string.text_outline_none)) },
                )
            }
            ColorRow(style.outline) { style = style.copy(outline = it) }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.text_shadow))
                Switch(checked = style.shadow, onCheckedChange = { style = style.copy(shadow = it) })
            }
            Weight(style) { style = it }
        }
        Button(
            onClick = {
                onDone(style)
                onDismiss()
            },
            enabled = !editText || style.text.isNotBlank(),
            modifier = Modifier.fillMaxWidth().padding(16.dp),
        ) { Text(stringResource(R.string.editor_done)) }
    }
}

/** The words, typed in the chosen font. */
@Composable
private fun TextInput(
    style: TextStyle,
    typefaceOf: (String) -> Typeface,
    onChange: (TextStyle) -> Unit,
) {
    OutlinedTextField(
        value = style.text,
        onValueChange = { onChange(style.copy(text = it)) },
        label = { Text(stringResource(R.string.text_label)) },
        textStyle =
            MaterialTheme.typography.titleLarge.copy(
                fontFamily = remember(style.font) { FontFamily(typefaceOf(style.font)) },
            ),
        modifier = Modifier.fillMaxWidth(),
    )
}

/** Bold, italic and alignment. */
@Composable
private fun Weight(
    style: TextStyle,
    onChange: (TextStyle) -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(
            selected = style.bold,
            onClick = { onChange(style.copy(bold = !style.bold)) },
            label = { Text(stringResource(R.string.text_bold), fontWeight = FontWeight.Bold) },
        )
        FilterChip(
            selected = style.italic,
            onClick = { onChange(style.copy(italic = !style.italic)) },
            label = { Text(stringResource(R.string.text_italic), fontStyle = FontStyle.Italic) },
        )
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ALIGNMENTS.forEach { (align, label) ->
            FilterChip(
                selected = style.align == align,
                onClick = { onChange(style.copy(align = align)) },
                label = { Text(stringResource(label)) },
            )
        }
    }
}

@Composable
private fun FontChoice(
    selected: String,
    typefaceOf: (String) -> Typeface,
    onPick: (String) -> Unit,
) {
    val context = LocalContext.current
    val fonts = remember { Fonts(context.applicationContext) }
    val scope = rememberCoroutineScope()
    var imported by remember { mutableStateOf(fonts.imported()) }
    var failed by remember { mutableStateOf(false) }
    val picker =
        rememberLauncherForActivityResult(OpenDocument()) { uri ->
            if (uri != null) {
                scope.launch {
                    val font = withContext(Dispatchers.IO) { fonts.import(uri) }
                    failed = font == null
                    imported = fonts.imported()
                    font?.let(onPick)
                }
            }
        }

    @Composable
    fun chip(
        font: String,
        name: String,
    ) {
        val family = remember(font) { FontFamily(typefaceOf(font)) }
        FilterChip(
            selected = selected == font,
            onClick = { onPick(font) },
            label = { Text(name, fontFamily = family) },
        )
    }

    Text(stringResource(R.string.text_font))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        BUNDLED.forEach { (font, name) -> chip(font, name) }
    }
    if (imported.isNotEmpty()) {
        Text(stringResource(R.string.text_my_fonts))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            imported.forEach { chip(it, it.substringAfter(':').substringBeforeLast('.')) }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        // Font files have no reliable type, so any file is offered and checked after picking.
        TextButton(onClick = { picker.launch(arrayOf("*/*")) }) { Text(stringResource(R.string.text_import_font)) }
        if (selected in imported) {
            TextButton(onClick = {
                fonts.delete(selected)
                imported = fonts.imported()
                onPick(TextStyle().font)
            }) { Text(stringResource(R.string.editor_delete)) }
        }
    }
    if (failed) Text(stringResource(R.string.text_import_failed), color = MaterialTheme.colorScheme.error)
}
