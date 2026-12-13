package net.waffelo.koboldpress.ui.print

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import net.waffelo.koboldpress.bluetooth.store.SavedPrinter
import net.waffelo.koboldpress.document.raster.Raster
import net.waffelo.koboldpress.ui.printer.FakeRepository
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class PrintViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val repo = FakeRepository().apply { saved.value = SavedPrinter("11:22:33:44:55:66", "Canon") }

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.viewModel(source: PageSource = PageSource { _, _, _ -> Raster(1280, 1920) }) =
        PrintViewModel(repo, source, dispatcher).also { advanceUntilIdle() }

    @Test
    fun `a double tap sends one job`() =
        runTest(dispatcher) {
            val model = viewModel()
            model.pick("content://photo")
            advanceUntilIdle()
            assertTrue(model.state.value.canPrint)

            model.print()
            model.print()
            advanceUntilIdle()
            model.print()
            advanceUntilIdle()

            assertEquals(1, repo.printed.size)
            assertTrue(model.state.value.printing)
        }

    @Test
    fun `the page cannot change once Print was tapped`() =
        runTest(dispatcher) {
            val model = viewModel()
            model.pick("content://photo")
            advanceUntilIdle()

            model.print()
            model.rotate()
            advanceUntilIdle()

            assertEquals(0, model.state.value.quarterTurns)
        }

    @Test
    fun `an unreadable photo cannot be printed`() =
        runTest(dispatcher) {
            val model = viewModel { _, _, _ -> error("broken") }
            model.pick("content://photo")
            advanceUntilIdle()

            assertTrue(model.state.value.loadFailed)
            assertFalse(model.state.value.canPrint)
            model.print()
            advanceUntilIdle()
            assertEquals(0, repo.printed.size)
        }
}
