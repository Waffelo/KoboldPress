// detekt does not treat the testDebug source set as tests.
@file:Suppress("MagicNumber", "FunctionNaming")

package net.waffelo.koboldpress.printer

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import net.waffelo.koboldpress.protocol.PrintState
import net.waffelo.koboldpress.protocol.PrinterClient
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class FakePrinterTransportTest {
    @Test
    fun `prints through all progress steps`() =
        runTest {
            val client = PrinterClient(FakePrinterTransport { testScheduler.currentTime }, backgroundScope)
            client.connect()
            client.snapshot()

            val states = client.print(ByteArray(20_000)).toList()

            val steps = states.filterIsInstance<PrintState.Printing>().map { it.percent }.distinct()
            assertEquals(listOf(0, 25, 50, 75, 100), steps)
            assertEquals(PrintState.Done, states.last())
            assertTrue(currentTime >= 50_000)
        }
}
