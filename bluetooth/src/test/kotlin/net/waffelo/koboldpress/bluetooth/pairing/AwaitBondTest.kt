package net.waffelo.koboldpress.bluetooth.pairing

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.time.Duration.Companion.seconds

class AwaitBondTest {
    @Test
    fun `cancellation is not turned into a failed bond`() {
        runBlocking {
            var returned = false
            val job =
                launch(start = CoroutineStart.UNDISPATCHED) {
                    awaitBond(flow { awaitCancellation() }, 60.seconds)
                    returned = true
                }
            job.cancelAndJoin()
            assertFalse(returned)
        }
    }

    @Test
    fun `an illegal state from bonding is a failure`() {
        runBlocking {
            val result = awaitBond(flow { error("createBond() refused") }, 60.seconds)
            assertEquals(BondResult.Failed("createBond() refused"), result)
        }
    }

    @Test
    fun `an immediately bonded device was already bonded`() {
        runBlocking { assertEquals(BondResult.AlreadyBonded, awaitBond(flowOf(BondState.Bonded), 60.seconds)) }
    }
}
