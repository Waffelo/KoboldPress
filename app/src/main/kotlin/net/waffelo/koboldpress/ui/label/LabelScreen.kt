package net.waffelo.koboldpress.ui.label

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import net.waffelo.koboldpress.R
import net.waffelo.koboldpress.document.label.CodeKind
import net.waffelo.koboldpress.document.label.LABEL_COUNTS
import net.waffelo.koboldpress.document.label.LabelContent
import net.waffelo.koboldpress.document.label.labelSheet
import net.waffelo.koboldpress.document.label.wifiPayload
import net.waffelo.koboldpress.render.Fonts
import net.waffelo.koboldpress.render.textAspect
import net.waffelo.koboldpress.ui.components.PagePreview
import net.waffelo.koboldpress.ui.editor.HandOff

private const val MAX_LINES = 3
private val PREVIEW_HEIGHT = 220.dp

private enum class Code { None, Qr, Barcode, Wifi }

/** What one label's fields hold. */
private data class Form(
    val text: String = "",
    val code: Code = Code.None,
    val value: String = "",
    val ssid: String = "",
    val password: String = "",
) {
    fun content(): LabelContent =
        when (code) {
            Code.None -> LabelContent(text)
            Code.Qr -> LabelContent(text, value)
            Code.Barcode -> LabelContent(text, value, CodeKind.Code128)
            Code.Wifi -> LabelContent(text, if (ssid.isEmpty()) "" else wifiPayload(ssid, password))
        }
}

private val FormsSaver =
    listSaver<List<Form>, String>(
        save = { forms -> forms.flatMap { listOf(it.text, it.code.name, it.value, it.ssid, it.password) } },
        restore = { saved -> saved.chunked(5).map { Form(it[0], Code.valueOf(it[1]), it[2], it[3], it[4]) } },
    )

/** Fills in a label sheet; [onCreate] takes it to the editor. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LabelScreen(
    onBack: () -> Unit,
    onCreate: (HandOff) -> Unit,
) {
    val context = LocalContext.current
    val fonts = remember { Fonts(context.applicationContext) }
    var count by rememberSaveable { mutableIntStateOf(1) }
    var copies by rememberSaveable { mutableStateOf(true) }
    var forms by rememberSaveable(stateSaver = FormsSaver) {
        mutableStateOf(List(LABEL_COUNTS.last()) { Form() })
    }
    val labels = List(count) { forms[if (copies) 0 else it].content() }
    val sheet = remember(labels) { labelSheet(labels) { textAspect(it, fonts.typeface(it.font)) } }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.feature_label_maker_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.action_back))
                    }
                },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            // The preview stays in sight while the fields scroll.
            val drawn = remember(sheet) { labelHandOff(sheet) }
            PagePreview(
                drawn.document,
                fonts::typeface,
                drawn.bitmaps::getValue,
                Modifier.height(PREVIEW_HEIGHT).align(Alignment.CenterHorizontally),
                smooth = true,
            )
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Sheet(count, copies, { count = it }, { copies = it })
                repeat(if (copies) 1 else count) { index ->
                    if (!copies && count > 1) {
                        Text(
                            stringResource(R.string.label_number, index + 1),
                            style = MaterialTheme.typography.titleSmall,
                        )
                    }
                    Fields(forms[index]) { changed -> forms = forms.toMutableList().also { it[index] = changed } }
                }
                if (sheet.smallText) Warning(R.string.label_small_text)
                if (sheet.smallCode) Warning(R.string.label_small_code)
                if (sheet.badCode) Warning(R.string.label_bad_code)
                Button(
                    onClick = { onCreate(drawn) },
                    enabled = !sheet.badCode && labels.any { it.text.isNotBlank() || it.code.isNotEmpty() },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.label_create)) }
            }
        }
    }
}

/** How many labels, and whether they are all the same. */
@Composable
private fun Sheet(
    count: Int,
    copies: Boolean,
    onCount: (Int) -> Unit,
    onCopies: (Boolean) -> Unit,
) {
    Text(stringResource(R.string.label_per_sheet))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        LABEL_COUNTS.forEach {
            FilterChip(selected = count == it, onClick = { onCount(it) }, label = { Text(it.toString()) })
        }
    }
    if (count > 1) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.label_copies))
            Switch(checked = copies, onCheckedChange = onCopies)
        }
    }
}

@Composable
private fun Warning(message: Int) {
    Text(stringResource(message), color = MaterialTheme.colorScheme.error)
}

@Composable
private fun Fields(
    form: Form,
    onChange: (Form) -> Unit,
) {
    val full = Modifier.fillMaxWidth()

    @Composable
    fun field(
        value: String,
        label: Int,
        change: (String) -> Form,
    ) = OutlinedTextField(value, { onChange(change(it)) }, full, label = { Text(stringResource(label)) })

    field(form.text, R.string.text_label) { form.copy(text = it.lines().take(MAX_LINES).joinToString("\n")) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(
            Code.None to R.string.label_code_none,
            Code.Qr to R.string.label_code_qr,
            Code.Barcode to R.string.label_code_barcode,
            Code.Wifi to R.string.label_code_wifi,
        ).forEach { (code, label) ->
            FilterChip(
                selected = form.code == code,
                onClick = { onChange(form.copy(code = code)) },
                label = { Text(stringResource(label)) },
            )
        }
    }
    when (form.code) {
        Code.None -> {
            Unit
        }

        Code.Qr, Code.Barcode -> {
            field(form.value, R.string.label_code_value) { form.copy(value = it) }
        }

        Code.Wifi -> {
            field(form.ssid, R.string.label_wifi_name) { form.copy(ssid = it) }
            field(form.password, R.string.label_wifi_password) { form.copy(password = it) }
        }
    }
}
