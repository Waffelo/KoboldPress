package net.waffelo.koboldpress.render

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

private const val IMPORTED = "file:"
private const val MAX_BYTES = 20L * 1024 * 1024
private val cache = ConcurrentHashMap<String, Typeface>()

/** The bundled fonts and the ones the user imported. A font that is gone falls back to the default. */
class Fonts(
    private val context: Context,
) {
    private val directory get() = File(context.filesDir, "fonts")

    /** Ids of the imported fonts. */
    fun imported(): List<String> =
        directory
            .list()
            .orEmpty()
            .sorted()
            .map { IMPORTED + it }

    fun typeface(font: String): Typeface =
        cache.getOrPut(font) {
            if (font.startsWith(IMPORTED)) {
                load(File(directory, font.removePrefix(IMPORTED))) ?: return Typeface.DEFAULT
            } else {
                runCatching { Typeface.createFromAsset(context.assets, "fonts/$font.ttf") }
                    .getOrDefault(Typeface.DEFAULT)
            }
        }

    /** Copies a picked TTF or OTF into app storage. Returns its id, or null if it is not a usable font. Blocking. */
    fun import(uri: Uri): String? {
        val name = fileName(uri) ?: return null
        val target = File(directory.apply { mkdirs() }, name)
        // A font of the same name stays untouched unless the new file turns out to be good.
        val temp = File(context.cacheDir, "font-import")
        val usable =
            runCatching { copy(uri, temp) }.isSuccess && load(temp) != null && temp.renameTo(target)
        temp.delete()
        cache.remove(IMPORTED + name)
        return (IMPORTED + name).takeIf { usable }
    }

    fun delete(font: String) {
        if (!font.startsWith(IMPORTED)) return
        File(directory, font.removePrefix(IMPORTED)).delete()
        cache.remove(font)
    }

    private fun load(file: File): Typeface? =
        if (file.isFile) runCatching { Typeface.Builder(file).build() }.getOrNull() else null

    /** The picked file's name without any path, or null unless it ends in .ttf or .otf. */
    private fun fileName(uri: Uri): String? {
        val columns = arrayOf(OpenableColumns.DISPLAY_NAME)
        val name =
            context.contentResolver.query(uri, columns, null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0) else null
            }
        return name
            ?.substringAfterLast('/')
            ?.takeIf { it.endsWith(".ttf", ignoreCase = true) || it.endsWith(".otf", ignoreCase = true) }
    }

    private fun copy(
        uri: Uri,
        target: File,
    ) {
        val input = context.contentResolver.openInputStream(uri) ?: throw IOException("No stream for $uri")
        input.use { from ->
            target.outputStream().use { to ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                var total = 0L
                while (true) {
                    val read = from.read(buffer)
                    if (read < 0) break
                    total += read
                    if (total > MAX_BYTES) throw IOException("The file is too large for a font")
                    to.write(buffer, 0, read)
                }
            }
        }
    }
}
