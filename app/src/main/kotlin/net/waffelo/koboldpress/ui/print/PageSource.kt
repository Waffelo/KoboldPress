package net.waffelo.koboldpress.ui.print

import android.content.Context
import androidx.core.net.toUri
import net.waffelo.koboldpress.document.raster.Raster
import net.waffelo.koboldpress.render.FitMode
import net.waffelo.koboldpress.render.composePage
import net.waffelo.koboldpress.render.decodePhoto
import net.waffelo.koboldpress.render.importPhoto
import java.io.File

/** Turns a picked photo into a composed page. Blocking: call off the main thread. */
fun interface PageSource {
    fun page(
        uri: String,
        mode: FitMode,
        quarterTurns: Int,
    ): Raster
}

class AndroidPageSource(
    private val context: Context,
) : PageSource {
    private var imported: Pair<String, File>? = null

    @Synchronized
    override fun page(
        uri: String,
        mode: FitMode,
        quarterTurns: Int,
    ): Raster {
        val file =
            imported?.takeIf { it.first == uri && it.second.exists() }?.second
                ?: importPhoto(context, uri.toUri()).also { imported = uri to it }
        val photo = decodePhoto(file)
        return composePage(photo, mode, quarterTurns).also { photo.recycle() }
    }
}
