package net.waffelo.koboldpress.ui.printer

import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import net.waffelo.koboldpress.R
import net.waffelo.koboldpress.ui.components.ComingSoonScreen
import net.waffelo.koboldpress.ui.components.FeatureColors

/** Placeholder for the printer screen; M1 Task 5 replaces it with pairing, connection and status. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PrinterStubScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    ComingSoonScreen(
        title = stringResource(R.string.printer_title),
        body = stringResource(R.string.printer_stub_body),
        icon = painterResource(R.drawable.ic_print),
        shape = MaterialShapes.Cookie7Sided,
        colors = FeatureColors(scheme.primaryContainer, scheme.onPrimaryContainer, scheme.primary, scheme.onPrimary),
        onBack = onBack,
        modifier = modifier,
    )
}
