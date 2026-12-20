package net.waffelo.koboldpress.printer

import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import net.waffelo.koboldpress.protocol.BlockingReason
import net.waffelo.koboldpress.protocol.PrintFailure
import net.waffelo.koboldpress.protocol.PrintState
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

class PrintQueueTest {
    @TempDir
    lateinit var dir: File

    private var sent = 0
    private var results = mutableListOf<PrintState>()

    private fun TestScope.queue(
        store: JobStore = JobStore(dir),
        onSend: PrintQueue.() -> Unit = {},
    ): PrintQueue {
        lateinit var queue: PrintQueue
        queue =
            PrintQueue(store, this, { "Zoe" }) { _, _, emit ->
                sent++
                queue.onSend()
                emit(results.removeFirstOrNull() ?: PrintState.Done)
            }
        return queue
    }

    private fun PrintQueue.statuses() =
        store.index.value.jobs
            .map { it.status }

    private val jpeg = { byteArrayOf(1, 2, 3) }

    @Test
    fun `print now prints every copy and keeps them as history`() =
        runTest {
            val queue = queue()
            queue.printNow(3, "Print", jpeg)
            advanceUntilIdle()
            assertEquals(3, sent)
            assertEquals(PrintState.Done, queue.state.value)
            assertEquals(List(3) { JobStatus.Done }, queue.statuses())
            assertEquals(
                "Zoe",
                queue.store.index.value.jobs
                    .first()
                    .printer,
            )
        }

    @Test
    fun `a failed print now stops and leaves nothing behind`() =
        runTest {
            results = mutableListOf(PrintState.Failed(PrintFailure.LinkLost, true))
            val queue = queue()
            queue.printNow(3, "Print", jpeg)
            advanceUntilIdle()
            assertEquals(1, sent)
            assertEquals(emptyList(), queue.statuses())
        }

    @Test
    fun `stop lets the current sheet finish and prints no more`() =
        runTest {
            val queue = queue { stop() }
            queue.printNow(3, "Print", jpeg)
            advanceUntilIdle()
            assertEquals(1, sent)
            assertEquals(PrintState.Done, queue.state.value)
            assertEquals(listOf(JobStatus.Done), queue.statuses())
        }

    @Test
    fun `adding counts as running until the sheet is stored`() =
        runTest {
            val queue = queue()
            queue.add(1, "Print", jpeg)
            // The service that keeps the process alive follows this.
            assertEquals(true, queue.running.value)
            assertEquals(1, queue.saving.value)
            advanceUntilIdle()
            assertEquals(false, queue.running.value)
            assertEquals(0, queue.saving.value)
            assertEquals(listOf(JobStatus.Waiting), queue.statuses())
        }

    @Test
    fun `queued jobs wait for resume`() =
        runTest {
            val queue = queue()
            queue.add(2, "Print", jpeg)
            advanceUntilIdle()
            assertEquals(0, sent)
            queue.resume()
            advanceUntilIdle()
            assertEquals(2, sent)
        }

    @Test
    fun `a batch is queued in order and started`() =
        runTest {
            val queue = queue()
            queue.addAll(1, "Batch", listOf({ byteArrayOf(1) }, { byteArrayOf(2) }), start = true)
            advanceUntilIdle()
            assertEquals(2, sent)
            val written =
                queue.store.index.value.jobs
                    .map { queue.store.file(it.id).readBytes()[0] }
            assertEquals(listOf<Byte>(1, 2), written)
        }

    @Test
    fun `each sheet of a batch can carry its own mode`() =
        runTest {
            val queue = queue()
            queue.addAll(
                1,
                "Poster",
                listOf({ byteArrayOf(1) }, { byteArrayOf(2) }),
                start = false,
            ) { "Poster ${it + 1}/2" }
            advanceUntilIdle()
            assertEquals(
                listOf("Poster 1/2", "Poster 2/2"),
                queue.store.index.value.jobs
                    .map { it.mode },
            )
        }

    @Test
    fun `an emptied queue pauses again, so later sheets wait`() =
        runTest {
            val queue = queue()
            queue.add(1, "Print", jpeg)
            queue.resume()
            advanceUntilIdle()
            assertEquals(true, queue.paused.value)
            queue.add(3, "Print", jpeg)
            queue.printNow(1, "Print", jpeg)
            advanceUntilIdle()
            assertEquals(2, sent)
        }

    @Test
    fun `queued sheets are not the print button's business`() =
        runTest {
            val queue = queue()
            queue.add(2, "Print", jpeg)
            advanceUntilIdle()
            queue.resume()
            advanceUntilIdle()
            assertEquals(null, queue.ownState.value)
            assertEquals(PrintState.Done, queue.state.value)
        }

    @Test
    fun `print during a queue run goes next`() =
        runTest {
            var asked = false
            val queue =
                queue {
                    if (!asked) {
                        asked = true
                        printNow(1, "Collage", jpeg)
                    }
                }
            queue.add(2, "Print", jpeg)
            advanceUntilIdle()
            queue.resume()
            advanceUntilIdle()
            assertEquals(3, sent)
            assertEquals(PrintState.Done, queue.ownState.value)
        }

    @Test
    fun `a batch counts as running while it is being made`() =
        runTest {
            val queue = queue()
            queue.addAll(1, "Batch", listOf(jpeg), start = true)
            assertEquals(true, queue.running.value)
            advanceUntilIdle()
            assertEquals(false, queue.running.value)
        }

    @Test
    fun `a broken index keeps the pictures`() {
        JobStore(dir).add(jpeg(), "Print", queued = true, copies = 1)
        File(dir, "index.json").writeText("")
        val again = JobStore(dir)
        assertEquals(true, again.file(1).exists())
    }

    @Test
    fun `print now leaves a paused queue alone`() =
        runTest {
            val queue = queue()
            queue.add(1, "Print", jpeg)
            queue.printNow(1, "Print", jpeg)
            advanceUntilIdle()
            assertEquals(1, sent)
            assertEquals(listOf(JobStatus.Waiting, JobStatus.Done), queue.statuses())
        }

    @Test
    fun `a failure pauses the queue and only retry sends that job again`() =
        runTest {
            results = mutableListOf(PrintState.Failed(PrintFailure.LinkLost, true))
            val queue = queue()
            queue.add(2, "Print", jpeg)
            advanceUntilIdle()
            queue.resume()
            advanceUntilIdle()
            assertEquals(true, queue.paused.value)
            assertEquals(listOf(JobStatus.Failed, JobStatus.Waiting), queue.statuses())
            queue.resume()
            advanceUntilIdle()
            assertEquals(2, sent)
            queue.retry(
                queue.store.index.value.jobs
                    .first()
                    .id,
            )
            queue.resume()
            advanceUntilIdle()
            assertEquals(3, sent)
        }

    @Test
    fun `an empty tray keeps the job waiting`() =
        runTest {
            results = mutableListOf(PrintState.Failed(PrintFailure.Blocked(BlockingReason.OutOfPaper), false))
            val queue = queue()
            queue.add(1, "Print", jpeg)
            advanceUntilIdle()
            queue.resume()
            advanceUntilIdle()
            assertEquals(listOf(JobStatus.Waiting), queue.statuses())
        }

    @Test
    fun `reopening keeps the queue, forgets an unfinished print and fails a cut off job`() =
        runTest {
            val store = JobStore(dir)
            store.add(jpeg(), "Print", queued = true, copies = 2)
            store.add(jpeg(), "Print", queued = false, copies = 1)
            store.update(1) { it.copy(status = JobStatus.Printing) }
            val again = JobStore(dir)
            assertEquals(
                listOf(JobStatus.Failed, JobStatus.Waiting),
                again.index.value.jobs
                    .map { it.status },
            )
            assertEquals(false, again.file(3).exists())
        }

    @Test
    fun `history is trimmed to the limit, oldest first`() {
        var time = 0L
        val store = JobStore(dir) { time++ }
        store.add(jpeg(), "Print", queued = false, copies = 3)
        store.index.value.jobs
            .forEach { store.done(it.id, null) }
        store.setLimit(2)
        assertEquals(
            listOf(2L, 3L),
            store.index.value.jobs
                .map { it.id },
        )
        assertEquals(false, store.file(1).exists())
    }
}
