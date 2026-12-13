package net.waffelo.koboldpress.bluetooth.store

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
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

    @Test
    fun persistsAcrossReopen() =
        runTest(UnconfinedTestDispatcher()) {
            val file = File(dir, "reopen.preferences_pb")
            val job = Job()
            val scope1 = CoroutineScope(job)
            SavedPrinterStore(PreferenceDataStoreFactory.create(scope = scope1) { file })
                .upsert(SavedPrinter("AA:AA", "One", stickerOffsetXmm = 0.4f))
            job.cancelAndJoin()
            val reopened = newStore("reopen.preferences_pb")
            assertEquals(
                0.4f,
                reopened.printers
                    .first()
                    .single()
                    .stickerOffsetXmm,
            )
            assertEquals("AA:AA", reopened.defaultPrinter.first()?.address)
        }

    @Test
    fun unparseableStoredListIsNeverOverwritten() =
        runTest(UnconfinedTestDispatcher()) {
            val ds = PreferenceDataStoreFactory.create(scope = backgroundScope) { File(dir, "bad.preferences_pb") }
            val key = stringPreferencesKey("printers_json")
            ds.edit { it[key] = "{garbage" }
            val s = SavedPrinterStore(ds)
            assertThrows<IllegalStateException> { s.upsert(SavedPrinter("AA:AA", "One")) }
            assertEquals("{garbage", ds.data.first()[key])
            assertEquals(emptyList<SavedPrinter>(), s.printers.first())
        }
}
