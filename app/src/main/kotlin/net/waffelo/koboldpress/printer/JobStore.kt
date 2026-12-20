package net.waffelo.koboldpress.printer

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

enum class JobStatus { Waiting, Printing, Failed, Done }

/**
 * One sheet. A [queued] job was added to the queue and is kept until removed; one from the Print button is
 * dropped if it does not print. A [JobStatus.Done] job is a history entry.
 */
@Serializable
data class PrintJob(
    val id: Long,
    val status: JobStatus,
    val mode: String,
    val queued: Boolean,
    val created: Long,
    val printed: Long? = null,
    val printer: String? = null,
)

/** History keeps [limit] sheets; 0 keeps everything. */
@Serializable
data class JobIndex(
    val jobs: List<PrintJob> = emptyList(),
    val limit: Int = DEFAULT_HISTORY_LIMIT,
)

const val DEFAULT_HISTORY_LIMIT = 200

private const val INDEX = "index.json"

/**
 * The queue and the history: one JPEG per sheet plus a JSON index in [dir].
 *
 * shortcut: the whole index is rewritten on the caller's thread; move to Room if history grows past a few hundred.
 */
class JobStore(
    private val dir: File,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val state = MutableStateFlow(load())
    val index: StateFlow<JobIndex> = state.asStateFlow()

    fun file(id: Long): File = File(dir, "$id.jpg")

    @Synchronized
    fun add(
        jpeg: ByteArray,
        mode: String,
        queued: Boolean,
        copies: Int,
    ) {
        dir.mkdirs()
        val onDisk = dir.listFiles()?.mapNotNull { it.name.removeSuffix(".jpg").toLongOrNull() }.orEmpty()
        val first = (state.value.jobs.map { it.id } + onDisk).maxOrNull()?.plus(1) ?: 1L
        val added =
            (first until first + copies).map { id ->
                file(id).writeBytes(jpeg)
                PrintJob(id, JobStatus.Waiting, mode, queued, now())
            }
        save(state.value.copy(jobs = state.value.jobs + added))
    }

    /** Marks a waiting job as being printed. @return false if it was removed or is not waiting. */
    @Synchronized
    fun claim(id: Long): Boolean {
        if (state.value.jobs.none { it.id == id && it.status == JobStatus.Waiting }) return false
        update(id) { it.copy(status = JobStatus.Printing) }
        return true
    }

    @Synchronized
    fun update(
        id: Long,
        transform: (PrintJob) -> PrintJob,
    ) = save(state.value.copy(jobs = state.value.jobs.map { if (it.id == id) transform(it) else it }))

    @Synchronized
    fun done(
        id: Long,
        printer: String?,
    ) {
        update(id) { it.copy(status = JobStatus.Done, printed = now(), printer = printer) }
        trim()
    }

    @Synchronized
    fun setLimit(limit: Int) {
        save(state.value.copy(limit = limit))
        trim()
    }

    @Synchronized
    fun remove(which: (PrintJob) -> Boolean) {
        val (gone, kept) = state.value.jobs.partition(which)
        if (gone.isEmpty()) return
        save(state.value.copy(jobs = kept))
        gone.forEach { file(it.id).delete() }
    }

    private fun trim() {
        val limit = state.value.limit
        if (limit == 0) return
        val old =
            state.value.jobs
                .filter { it.status == JobStatus.Done }
                .sortedByDescending { it.printed }
                .drop(limit)
                .map { it.id }
                .toSet()
        remove { it.id in old }
    }

    private fun save(next: JobIndex) {
        try {
            dir.mkdirs()
            val temp = File(dir, "$INDEX.tmp")
            FileOutputStream(temp).use {
                it.write(Json.encodeToString(next).toByteArray())
                it.fd.sync()
            }
            if (!temp.renameTo(File(dir, INDEX))) throw IOException("Cannot replace the job index")
        } catch (
            // A full disk must not stop the print that is running; the list stays right until the app closes.
            ignored: IOException,
        ) {
        }
        state.value = next
    }

    /** A job cut off while printing has used its sheet; an unfinished Print is forgotten. */
    private fun load(): JobIndex {
        val stored = read() ?: return JobIndex()
        val jobs =
            stored.jobs
                .filterNot { !it.queued && it.status != JobStatus.Done }
                .map { if (it.status == JobStatus.Printing) it.copy(status = JobStatus.Failed) else it }
        val names = jobs.map { "${it.id}.jpg" }.toSet()
        dir.listFiles { f -> f.extension == "jpg" && f.name !in names }?.forEach { it.delete() }
        return stored.copy(jobs = jobs)
    }

    /** Null if there is no usable index. A broken one is set aside and no picture is deleted. */
    private fun read(): JobIndex? {
        val file = File(dir, INDEX)
        return try {
            Json.decodeFromString<JobIndex>(file.readText())
        } catch (
            @Suppress("SwallowedException") e: IOException,
        ) {
            null
        } catch (
            @Suppress("SwallowedException") e: SerializationException,
        ) {
            file.renameTo(File(dir, "$INDEX.broken"))
            null
        }
    }
}
