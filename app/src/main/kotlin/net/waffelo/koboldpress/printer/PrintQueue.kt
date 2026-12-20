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
import java.io.IOException

/**
 * Prints jobs one at a time. **Each job uses a sheet.** Jobs from [printNow] run first and at once; queued
 * jobs run only after [resume]. The queue pauses at the first failure and whenever it has nothing left, so
 * nothing prints unasked.
 *
 * [state] and [copy] describe any run; [ownState] and [ownCopy] only what the Print button asked for.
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
    private val mutableOwnState = MutableStateFlow<PrintState?>(null)
    private val mutableOwnCopy = MutableStateFlow<CopyProgress?>(null)
    private val mutablePaused = MutableStateFlow(true)
    private val mutableRunning = MutableStateFlow(false)
    private val mutableSaving = MutableStateFlow(0)

    /** How many additions to the queue are still being made. */
    val saving: StateFlow<Int> = mutableSaving.asStateFlow()

    /** The current or last run, null if there is none. Done only after its last sheet. */
    val state: StateFlow<PrintState?> = mutableState.asStateFlow()

    /** Which sheet of the run is printing, null for a single one. */
    val copy: StateFlow<CopyProgress?> = mutableCopy.asStateFlow()
    val ownState: StateFlow<PrintState?> = mutableOwnState.asStateFlow()
    val ownCopy: StateFlow<CopyProgress?> = mutableOwnCopy.asStateFlow()
    val paused: StateFlow<Boolean> = mutablePaused.asStateFlow()

    /** True from the moment printing is asked for, while the sheets are still being made. */
    val running: StateFlow<Boolean> = mutableRunning.asStateFlow()

    /** Tells [one] to give up before anything is sent. */
    @Volatile
    var stopRequested = false
        private set

    // All guarded by this.
    private var looping = false
    private var preparing = 0
    private var direct = false
    private var directPrinted = 0
    private var currentDirect = false
    private var directStopped = false
    private var batchStopped = false

    /** @return false, and nothing happens, while an earlier [printNow] is not finished. */
    @Synchronized
    fun printNow(
        copies: Int,
        mode: String,
        prepare: () -> ByteArray,
    ): Boolean {
        if (direct) return false
        direct = true
        directStopped = false
        directPrinted = 0
        preparing++
        mutableRunning.value = true
        mutableOwnCopy.value = null
        mutableOwnState.value = PrintState.Preparing
        if (!looping) {
            mutableCopy.value = null
            mutableState.value = PrintState.Preparing
        }
        scope.launch {
            val jpeg = prepare()
            synchronized(this@PrintQueue) {
                preparing--
                val stored = !directStopped && add(jpeg, mode, queued = false, copies = copies)
                if (!stored) {
                    direct = false
                    // There is no reason of its own for a full disk.
                    mutableOwnState.value =
                        PrintState.Failed(PrintFailure.NotStarted, false).takeUnless { directStopped }
                }
                kick()
            }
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
        modeOf: (index: Int) -> String = { mode },
    ) {
        // Running while the sheets are made, so the service keeps the process alive until they are stored.
        synchronized(this) {
            preparing++
            if (start) batchStopped = false
            mutableRunning.value = true
            mutableSaving.value++
        }
        scope.launch {
            sheets.forEachIndexed { i, sheet -> add(sheet(), modeOf(i), queued = true, copies = copies) }
            synchronized(this@PrintQueue) {
                preparing--
                mutableSaving.value--
                if (start) {
                    if (!batchStopped) mutablePaused.value = false
                    kick()
                } else {
                    mutableRunning.value = looping || preparing > 0
                }
            }
        }
    }

    @Synchronized
    fun resume() {
        mutablePaused.value = false
        stopRequested = false
        kick()
    }

    fun pause() {
        mutablePaused.value = true
    }

    /** Lets the sheet in the printer finish and prints no more. */
    @Synchronized
    fun stop() {
        pause()
        batchStopped = true
        stopRequested = true
        stopDirect()
        // The shown total drops to the current sheet, which also takes the stop button away.
        mutableCopy.update { it?.copy(total = it.number) }
    }

    /** [stop] for the sheets of the Print button only; the queue goes on. */
    @Synchronized
    fun stopDirect() {
        if (!direct) return
        directStopped = true
        store.remove { !it.queued && it.status == JobStatus.Waiting }
        mutableOwnCopy.update { it?.copy(total = it.number) }
        if (currentDirect) {
            stopRequested = true
        } else {
            direct = false
            mutableOwnState.value = null
        }
    }

    /** Puts a failed job back in line. */
    fun retry(id: Long) =
        store.update(id) { job ->
            if (job.status == JobStatus.Failed) job.copy(status = JobStatus.Waiting) else job
        }

    /** Removes anything but the job being printed. */
    fun remove(id: Long) = store.remove { it.id == id && it.status != JobStatus.Printing }

    /** Forgets the result of a finished print. */
    @Synchronized
    fun clear() {
        if (direct) return
        mutableOwnState.value = null
        mutableOwnCopy.value = null
    }

    private fun add(
        jpeg: ByteArray,
        mode: String,
        queued: Boolean,
        copies: Int,
    ): Boolean =
        try {
            store.add(jpeg, mode, queued, copies)
            true
        } catch (
            @Suppress("SwallowedException") e: IOException,
        ) {
            false
        }

    @Synchronized
    private fun kick() {
        if (looping) return
        looping = true
        scope.launch { run() }
    }

    private fun waiting(): List<PrintJob> =
        store.index.value.jobs
            .filter { it.status == JobStatus.Waiting }

    private fun eligible(): List<PrintJob> {
        val (queued, own) = waiting().partition { it.queued }
        return if (mutablePaused.value) own else own + queued
    }

    /** Claims the next job, or ends the run, in one step so a new job is not missed. */
    @Synchronized
    private fun take(printed: Int): PrintJob? {
        var job = eligible().firstOrNull()
        while (job != null && !store.claim(job.id)) job = eligible().firstOrNull()
        if (job == null) {
            pause()
            mutableCopy.value = null
            if (printed > 0) {
                mutableState.value = PrintState.Done
            } else if (mutableState.value !is PrintState.Failed) {
                mutableState.value = null
            }
            looping = false
            currentDirect = false
            mutableRunning.value = preparing > 0
            return null
        }
        currentDirect = !job.queued
        stopRequested = false
        val total = printed + 1 + eligible().size
        mutableCopy.value = CopyProgress(printed + 1, total).takeIf { total > 1 }
        publish(PrintState.Checking)
        if (currentDirect) {
            val own = directPrinted + 1 + waiting().count { !it.queued }
            mutableOwnCopy.value = CopyProgress(directPrinted + 1, own).takeIf { own > 1 }
        }
        return job
    }

    private fun publish(next: PrintState) {
        mutableState.value = next
        if (currentDirect) mutableOwnState.value = next
    }

    private suspend fun run() {
        var printed = 0
        while (true) {
            val job = take(printed) ?: return
            val result = print(job, first = printed == 0)
            when {
                result == PrintState.Done -> {
                    store.done(job.id, printerName())
                    printed++
                    if (!job.queued) finishDirectIfLast()
                }

                result is PrintState.Failed -> {
                    fail(job, result)
                    return
                }

                // Stopped before anything was sent.
                else -> {
                    stopped(job)
                }
            }
        }
    }

    @Synchronized
    private fun finishDirectIfLast() {
        directPrinted++
        if (waiting().any { !it.queued }) return
        direct = false
        mutableOwnCopy.value = null
        mutableOwnState.value = PrintState.Done
    }

    @Synchronized
    private fun stopped(job: PrintJob) {
        store.update(job.id) { it.copy(status = JobStatus.Waiting) }
        store.remove { !it.queued && it.status == JobStatus.Waiting }
        if (!job.queued) {
            direct = false
            mutableOwnCopy.value = null
            mutableOwnState.value = PrintState.Done.takeIf { directPrinted > 0 }
        }
    }

    /** Runs one job, passing on every state but the last, which only ends a run. */
    private suspend fun print(
        job: PrintJob,
        first: Boolean,
    ): PrintState? {
        val jpeg =
            try {
                store.file(job.id).readBytes()
            } catch (
                @Suppress("SwallowedException") e: IOException,
            ) {
                return PrintState.Failed(PrintFailure.NotStarted, false)
            }
        var last: PrintState? = null
        one(jpeg, first) {
            last = it
            if (it != PrintState.Done && it !is PrintState.Failed) publish(it)
        }
        return last?.takeIf { it == PrintState.Done || it is PrintState.Failed }
    }

    @Synchronized
    private fun fail(
        job: PrintJob,
        failure: PrintState.Failed,
    ) {
        pause()
        val noPaper = failure.reason == PrintFailure.Blocked(BlockingReason.OutOfPaper)
        store.update(job.id) { it.copy(status = if (noPaper) JobStatus.Waiting else JobStatus.Failed) }
        // Sheets of the Print button are dropped with the failure; say so if they were behind a queued one.
        if (!job.queued || waiting().any { !it.queued }) {
            direct = false
            mutableOwnState.value = if (job.queued) failure.copy(sheetMayBeUsed = false) else failure
        }
        store.remove { !it.queued && it.status != JobStatus.Done }
        mutableState.value = failure
        looping = false
        currentDirect = false
        mutableRunning.value = preparing > 0
    }
}
