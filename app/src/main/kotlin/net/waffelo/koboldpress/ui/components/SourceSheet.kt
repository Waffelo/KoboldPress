package net.waffelo.koboldpress.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import net.waffelo.koboldpress.R

/** The one place that asks where a photo comes from: the photo picker or the system Files app. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SourceSheet(
    onDismiss: () -> Unit,
    onPick: (fromFiles: Boolean) -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        listOf(false, true).forEach { fromFiles ->
            ListItem(
                headlineContent = {
                    Text(stringResource(if (fromFiles) R.string.import_files else R.string.import_gallery))
                },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                modifier =
                    Modifier.clickable {
                        onDismiss()
                        onPick(fromFiles)
                    },
            )
        }
    }
}
