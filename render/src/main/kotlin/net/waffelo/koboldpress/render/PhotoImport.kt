package net.waffelo.koboldpress.render

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import java.io.IOException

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
