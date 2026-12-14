package net.waffelo.koboldpress.ui.components

import android.graphics.Bitmap
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import net.waffelo.koboldpress.R
import net.waffelo.koboldpress.document.editor.Document
import net.waffelo.koboldpress.document.editor.PAGE_HEIGHT
import net.waffelo.koboldpress.document.editor.PAGE_WIDTH
import net.waffelo.koboldpress.render.drawDocument

/** The whole sheet, small. The height comes from [modifier]. */
@Composable
internal fun PagePreview(
    document: Document,
    typefaceOf: (String) -> Typeface,
    bitmapOf: (String) -> Bitmap,
    modifier: Modifier = Modifier,
    smooth: Boolean = false,
) {
    val description = stringResource(R.string.print_preview)
    Canvas(modifier.aspectRatio(PAGE_WIDTH / PAGE_HEIGHT).semantics { contentDescription = description }) {
        clipRect {
            drawIntoCanvas {
                drawDocument(it.nativeCanvas, document, size.width / PAGE_WIDTH, smooth, typefaceOf, bitmapOf)
            }
        }
    }
}
