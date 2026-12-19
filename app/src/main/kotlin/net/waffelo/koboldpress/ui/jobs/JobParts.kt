package net.waffelo.koboldpress.ui.jobs

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.core.graphics.scale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.waffelo.koboldpress.R
import net.waffelo.koboldpress.document.raster.PrinterRaster
import net.waffelo.koboldpress.document.raster.Raster
import java.io.File
import java.io.IOException

private const val SHEET_RATIO = 2f / 3f
private const val HALF_TURN = 180f
private const val THUMB_SAMPLE = 4

// Where PrinterRaster.prepare puts the picture on the printer's sheet.
private const val CONTENT_LEFT = 3
private const val CONTENT_TOP = 10
private const val CONTENT_WIDTH = 634
private const val CONTENT_HEIGHT = 1596

/** A stored sheet as the user saw it: the printer's JPEG is upside down and squeezed. */
@Composable
internal fun Thumbnail(
    file: File,
    modifier: Modifier = Modifier,
) {
    val image by produceState<Bitmap?>(null, file) {
        value =
            withContext(Dispatchers.IO) {
                BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = THUMB_SAMPLE })
            }
    }
    Box(modifier.aspectRatio(SHEET_RATIO)) {
        image?.let {
            Image(
                it.asImageBitmap(),
                stringResource(R.string.print_preview),
                Modifier.aspectRatio(SHEET_RATIO).rotate(HALF_TURN),
                contentScale = ContentScale.FillBounds,
            )
        }
    }
}

/** The stored sheet as a full page, for export. Blocking. */
internal fun uprightPage(file: File): Raster {
    val sheet = BitmapFactory.decodeFile(file.path) ?: throw IOException("Cannot read $file")
    val turn = Matrix().apply { postRotate(HALF_TURN) }
    val upright = Bitmap.createBitmap(sheet, CONTENT_LEFT, CONTENT_TOP, CONTENT_WIDTH, CONTENT_HEIGHT, turn, false)
    val page = upright.scale(PrinterRaster.PAGE_WIDTH, PrinterRaster.PAGE_HEIGHT)
    val pixels = IntArray(page.width * page.height)
    page.getPixels(pixels, 0, page.width, 0, 0, page.width, page.height)
    return Raster(page.width, page.height, pixels)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun JobScaffold(
    title: Int,
    onBack: () -> Unit,
    actions: @Composable () -> Unit = {},
    content: @Composable (androidx.compose.foundation.layout.PaddingValues) -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.action_back))
                    }
                },
                actions = { actions() },
            )
        },
        content = content,
    )
}

private val POSTER_MODE = Regex("""Poster (\d+)/(\d+)""")

/** The mode of a stored job as words: "Collage", or "Poster · Sheet 3 of 6". */
@Composable
internal fun modeLabel(mode: String): String {
    val poster = POSTER_MODE.matchEntire(mode)
    if (poster != null) {
        val (number, total) = poster.destructured
        return stringResource(R.string.feature_poster_title) + " · " +
            stringResource(R.string.poster_part, number.toInt(), total.toInt())
    }
    return stringResource(
        when (mode) {
            "Collage" -> R.string.feature_collage_title
            "Batch" -> R.string.feature_batch_print_title
            "Poster" -> R.string.feature_poster_title
            else -> R.string.feature_print_title
        },
    )
}
