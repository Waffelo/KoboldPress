package net.waffelo.koboldpress.printer

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import net.waffelo.koboldpress.protocol.PrintFailure
import net.waffelo.koboldpress.protocol.PrintState
import kotlin.test.Test
import kotlin.test.assertEquals

class PrintCopiesTest {
    private val state = MutableStateFlow<PrintState?>(null)
    private val copy = MutableStateFlow<CopyProgress?>(null)

    @Test
    fun `prints each copy and reports done only after the last`() =
        runTest {
            val seen = mutableListOf<PrintState?>()
            printCopies(3, state, copy) { _, emit ->
                emit(PrintState.Done)
                seen += state.value
            }
            assertEquals(listOf<PrintState?>(PrintState.Checking, PrintState.Checking, PrintState.Done), seen)
        }

    @Test
    fun `stops at the first failure`() =
        runTest {
            var sent = 0
            val failed = PrintState.Failed(PrintFailure.LinkLost, true)
            printCopies(3, state, copy) { _, emit ->
                sent++
                emit(failed)
            }
            assertEquals(1, sent)
            assertEquals<PrintState?>(failed, state.value)
        }

    @Test
    fun `stopping lets the current sheet finish and prints no more`() =
        runTest {
            var sent = 0
            var stop = false
            printCopies(3, state, copy, { stop }) { _, emit ->
                sent++
                stop = true
                emit(PrintState.Done)
            }
            assertEquals(1, sent)
            assertEquals<PrintState?>(PrintState.Done, state.value)
        }

    @Test
    fun `stopping between copies ends the job as done`() =
        runTest {
            var stop = false
            printCopies(3, state, copy, { stop }) { _, emit ->
                emit(PrintState.Done)
                stop = true
            }
            assertEquals<PrintState?>(PrintState.Done, state.value)
        }
}
