package net.waffelo.koboldpress.ui.label

import android.graphics.Bitmap
import android.graphics.Color
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import net.waffelo.koboldpress.document.label.CUT_SOURCE
import net.waffelo.koboldpress.document.label.CodeMatrix
import net.waffelo.koboldpress.document.label.LabelSheet
import net.waffelo.koboldpress.ui.editor.HandOff

// Modules are enlarged without filtering, so that their edges stay sharp on the page.
private const val CODE_WIDTH_PX = 1024
private const val BAR_HEIGHT_PX = 128

internal fun labelHandOff(sheet: LabelSheet): HandOff {
    val cut = createBitmap(1, 1).apply { eraseColor(Color.GRAY) }
    val bitmaps = sheet.codes.mapValues { (_, matrix) -> matrix.toBitmap() } + (CUT_SOURCE to cut)
    return HandOff(sheet.document, bitmaps, autoCorrect = false)
}

private fun CodeMatrix.toBitmap(): Bitmap {
    val pixels = IntArray(dark.size) { if (dark[it]) Color.BLACK else Color.WHITE }
    val modules = Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
    val times = maxOf(1, CODE_WIDTH_PX / width)
    val tall = if (height == 1) BAR_HEIGHT_PX else height * times
    return modules.scale(width * times, tall, filter = false)
}
