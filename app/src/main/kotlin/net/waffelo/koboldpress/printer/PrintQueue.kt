package net.waffelo.koboldpress.printer

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import net.waffelo.koboldpress.protocol.BlockingReason
import net.waffelo.koboldpress.protocol.PrintFailure
import net.waffelo.koboldpress.protocol.PrintState

/**
 * Prints jobs one at a time. **Each job uses a sheet.** Jobs from [printNow] run at once; queued jobs run
 * only while the queue is not paused. It starts paused, so nothing prints unasked after the app was closed,
 * and pauses at the first failure.
 *
 * @param one prints one JPEG; `first` is false when a sheet has just printed.
 */
@Suppress("TooManyFunctions") // one per thing the screens and the print button ask of the queue
class PrintQueue(
    val store: JobStore,
    private val scope: CoroutineScope,
    private val printerName: suspend () -> String?,
    private val one: suspend (jpeg: ByteArray, first: Boolean, emit: (PrintState) -> Unit) -> Unit,
) {
    private val mutableState = MutableStateFlow<PrintState?>(null)
    private val mutableCopy = MutableStateFlow<CopyProgress?>(null)
    private val mutablePaused = MutableStateFlow(true)
    private val mutableRunning = MutableStateFlow(false)

    /** The current or last print, null if there is none. Done only after the last sheet of a run. */
    val state: StateFlow<PrintState?> = mutableState.asStateFlow()

    /** Which sheet of the run is printing, null for a single one. */
    val copy: StateFlow<CopyProgress?> = mutableCopy.asStateFlow()
    val paused: StateFlow<Boolean> = mutablePaused.asStateFlow()
    val running: StateFlow<Boolean> = mutableRunning.asStateFlow()

    @Volatile
    var stopRequested = false
        private set

    /** @return false, and nothing happens, while another print runs. */
    @Synchronized
    fun printNow(
        copies: Int,
        mode: String,
        prepare: () -> ByteArray,
    ): Boolean {
        if (mutableRunning.value) return false
        begin()
        mutableState.value = PrintState.Preparing
        scope.launch {
            store.add(prepare(), mode, queued = false, copies = copies)
            run()
        }
        return true
    }

    /** Adds sheets without starting a paused queue. */
    fun add(
        copies: Int,
        mode: String,
        prepare: () -> ByteArray,
    ) = addAll(copies, mode, listOf(prepare), start = false)

    /** Adds the sheets one after another, in order, and then resumes the queue if [start]. */
    fun addAll(
        copies: Int,
        mode: String,
        sheets: List<() -> ByteArray>,
        start: Boolean,
    ) {
        scope.launch {
            sheets.forEach { store.add(it(), mode, queued = true, copies = copies) }
            if (start) resume()
        }
    }

    @Synchronized
    fun resume() {
        mutablePaused.value = false
        stopRequested = false
        if (!mutableRunning.value && next() != null) {
            begin()
            scope.launch { run() }
        }
    }

    fun pause() {
        mutablePaused.value = true
    }

    /** Lets the sheet in the printer finish and prints no more. */
    fun stop() {
        stopRequested = true
        pause()
        store.remove { !it.queued && it.status == JobStatus.Waiting }
        // The shown total drops to the current sheet, which also takes the stop button away.
        mutableCopy.update { it?.copy(total = it.number) }
    }

    /** Puts a failed job back in line. */
    fun retry(id: Long) =
        store.update(id) { job ->
            if (job.status == JobStatus.Failed) job.copy(status = JobStatus.Waiting) else job
        }

    /** Removes anything but the job being printed. */
    fun remove(id: Long) = store.remove { it.id == id && it.status != JobStatus.Printing }

    /** Forgets the result of a finished run. */
    @Synchronized
    fun clear() {
        if (mutableRunning.value) return
        mutableState.value = null
        mutableCopy.value = null
    }

    private fun begin() {
        mutableRunning.value = true
        stopRequested = false
    }

    private fun eligible(): List<PrintJob> {
        val waiting =
            store.index.value.jobs
                .filter { it.status == JobStatus.Waiting }
        val direct = waiting.filterNot { it.queued }
        return if (mutablePaused.value) direct else direct + waiting.filter { it.queued }
    }

    private fun next(): PrintJob? = eligible().firstOrNull()

    /** The next job, or null after marking the run finished, in one step so a new job is not missed. */
    @Synchronized
    private fun take(): PrintJob? = next().also { if (it == null) mutableRunning.value = false }

    private suspend fun run() {
        var printed = 0
        while (true) {
            val job = take() ?: break
            val total = printed + eligible().size
            mutableCopy.value = CopyProgress(printed + 1, total).takeIf { total > 1 }
            mutableState.value = PrintState.Checking
            store.update(job.id) { it.copy(status = JobStatus.Printing) }
            val result = print(job, first = printed == 0)
            when {
                result == PrintState.Done -> {
                    store.done(job.id, printerName())
                    printed++
                }

                result is PrintState.Failed -> {
                    fail(job, result)
                    synchronized(this) { mutableRunning.value = false }
                    mutableState.value = result
                    return
                }

                // Stopped before anything was sent.
                else -> {
                    store.update(job.id) { it.copy(status = JobStatus.Waiting) }
                    store.remove { !it.queued && it.status == JobStatus.Waiting }
                }
            }
        }
        mutableCopy.value = null
        mutableState.value = PrintState.Done.takeIf { printed > 0 }
    }

    /** Runs one job, passing on every state but Done, which only ends a run. */
    private suspend fun print(
        job: PrintJob,
        first: Boolean,
    ): PrintState? {
        var last: PrintState? = null
        one(store.file(job.id).readBytes(), first) {
            last = it
            if (it != PrintState.Done && it !is PrintState.Failed) mutableState.value = it
        }
        return last?.takeIf { it == PrintState.Done || it is PrintState.Failed }
    }

    private fun fail(
        job: PrintJob,
        failure: PrintState.Failed,
    ) {
        pause()
        val noPaper = failure.reason == PrintFailure.Blocked(BlockingReason.OutOfPaper)
        store.update(job.id) { it.copy(status = if (noPaper) JobStatus.Waiting else JobStatus.Failed) }
        store.remove { !it.queued && it.status != JobStatus.Done }
    }
}
