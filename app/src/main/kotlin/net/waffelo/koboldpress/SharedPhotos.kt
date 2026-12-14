package net.waffelo.koboldpress

import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import androidx.core.content.IntentCompat

/** The photos in a share intent. Only content URIs: a file URI could point into the app's own storage. */
internal fun Intent.sharedPhotos(): List<String> {
    val uris =
        when (action) {
            Intent.ACTION_SEND -> {
                listOfNotNull(IntentCompat.getParcelableExtra(this, Intent.EXTRA_STREAM, Uri::class.java))
            }

            Intent.ACTION_SEND_MULTIPLE -> {
                IntentCompat.getParcelableArrayListExtra(this, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
            }

            else -> {
                emptyList()
            }
        }
    return uris.filter { it.scheme == ContentResolver.SCHEME_CONTENT }.map { it.toString() }
}
