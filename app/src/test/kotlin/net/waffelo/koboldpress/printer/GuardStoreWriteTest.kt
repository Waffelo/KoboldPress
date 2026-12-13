package net.waffelo.koboldpress.printer

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import java.io.IOException
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GuardStoreWriteTest {
    private var corrupt = 0

    private suspend fun write(block: suspend () -> Unit) = guardStoreWrite({ corrupt++ }, block)

    @Test
    fun `cancellation is rethrown, not reported as a corrupt store`() =
        runTest {
            assertFailsWith<CancellationException> { write { throw CancellationException("cancelled") } }
            assertEquals(0, corrupt)
        }

    @Test
    fun `an unparseable store is reported as corrupt`() =
        runTest {
            assertFalse(write { error("not a JSON array") })
            assertEquals(1, corrupt)
        }

    @Test
    fun `an IO error fails the write without flagging the store`() =
        runTest {
            assertFalse(write { throw IOException("disk full") })
            assertEquals(0, corrupt)
        }

    @Test
    fun `a successful write returns true`() = runTest { assertTrue(write {}) }
}
