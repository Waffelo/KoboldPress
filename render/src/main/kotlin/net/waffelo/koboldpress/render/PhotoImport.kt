package net.waffelo.koboldpress.render

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import java.io.File
import java.io.IOException

private const val MAX_SIDE = 4096

/** Copies the picked photo into the cache at once, because the source URI may stop working. Blocking. */
@Throws(IOException::class)
fun importPhoto(
    context: Context,
    uri: Uri,
): File {
    val directory = File(context.cacheDir, "import").apply { mkdirs() }
    // shortcut: one photo at a time, keep every import once documents hold several (M3).
    directory.listFiles()?.forEach { it.delete() }
    val copy = File.createTempFile("photo", null, directory)
    val input = context.contentResolver.openInputStream(uri) ?: throw IOException("cannot open $uri")
    input.use { source -> copy.outputStream().use(source::copyTo) }
    return copy
}

/** Decodes upright (EXIF applied), the long side at most 4096 px. Blocking. */
@Throws(IOException::class)
fun decodePhoto(file: File): Bitmap = decode(ImageDecoder.createSource(file), MAX_SIDE)

/** Reads the picked photo into memory at once, the long side at most [maxSide] px. Blocking. */
@Throws(IOException::class)
fun decodePhoto(
    context: Context,
    uri: Uri,
    maxSide: Int,
): Bitmap = decode(ImageDecoder.createSource(context.contentResolver, uri), maxSide)

private fun decode(
    source: ImageDecoder.Source,
    maxSide: Int,
): Bitmap =
    ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        val long = maxOf(info.size.width, info.size.height)
        if (long > maxSide) {
            decoder.setTargetSize(
                maxOf(info.size.width * maxSide / long, 1),
                maxOf(info.size.height * maxSide / long, 1),
            )
        }
    }
