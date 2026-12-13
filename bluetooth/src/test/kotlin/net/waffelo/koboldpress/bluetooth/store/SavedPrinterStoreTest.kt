package net.waffelo.koboldpress.bluetooth.store

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class SavedPrinterStoreTest {
    @TempDir
    lateinit var dir: File

    private fun TestScope.newStore(name: String = "p.preferences_pb") =
        SavedPrinterStore(
            PreferenceDataStoreFactory.create(scope = backgroundScope) { File(dir, name) },
        )

    @Test
    fun emptyInitially() =
        runTest(UnconfinedTestDispatcher()) {
            val s = newStore()
            assertEquals(emptyList<SavedPrinter>(), s.printers.first())
            assertNull(s.defaultPrinter.first())
        }

    @Test
    fun upsertSetDefaultRemoveAndUpdate() =
        runTest(UnconfinedTestDispatcher()) {
            val s = newStore()
            s.upsert(SavedPrinter("aa:aa", "One"))
            s.upsert(SavedPrinter("BB:BB", "Two"))
            assertEquals("AA:AA", s.defaultPrinter.first()?.address)
            s.setDefault("BB:BB")
            assertEquals("Two", s.defaultPrinter.first()?.name)
            s.updateLastSeen("BB:BB", 55, "fw", 99L)
            assertEquals(55, s.printers.first()[1].lastBatteryPercent)
            s.remove("BB:BB")
            assertEquals("AA:AA", s.defaultPrinter.first()?.address)
            assertEquals(1, s.printers.first().size)
        }
}
