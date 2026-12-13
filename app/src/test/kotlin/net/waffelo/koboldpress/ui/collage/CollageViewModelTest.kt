package net.waffelo.koboldpress.ui.collage

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import net.waffelo.koboldpress.bluetooth.store.SavedPrinter
import net.waffelo.koboldpress.document.collage.Collage
import net.waffelo.koboldpress.document.raster.Raster
import net.waffelo.koboldpress.ui.printer.FakeRepository
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private data class FakePhoto(
    val uri: String,
) : CollagePhoto

private object FakePhotos : CollagePhotos {
    override fun load(uri: String): CollagePhoto = if (uri == "broken") error("broken") else FakePhoto(uri)

    override fun page(collage: Collage<CollagePhoto>) = Raster(1280, 1920)
}

@OptIn(ExperimentalCoroutinesApi::class)
class CollageViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val repo = FakeRepository().apply { saved.value = SavedPrinter("11:22:33:44:55:66", "Canon") }

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.viewModel() = CollageViewModel(repo, FakePhotos, dispatcher).also { advanceUntilIdle() }

    private val CollageViewModel.uris get() =
        state.value.collage.shown
            .map { (it.photo as FakePhoto?)?.uri }

    @Test
    fun `picked photos fill the slots and a broken one is reported`() =
        runTest(dispatcher) {
            val model = viewModel()
            model.add(listOf("a", "broken", "b", "c"))
            advanceUntilIdle()

            assertEquals(listOf("a", "b", "c"), model.uris)
            assertTrue(model.state.value.loadFailed)
            assertTrue(model.state.value.canPrint)
        }

    @Test
    fun `a collage with an empty slot cannot be printed`() =
        runTest(dispatcher) {
            val model = viewModel()
            model.add(listOf("a"))
            advanceUntilIdle()

            assertFalse(model.state.value.canPrint)
            model.print()
            advanceUntilIdle()
            assertEquals(0, repo.printed.size)
        }

    @Test
    fun `a chosen slot takes the picked photo`() =
        runTest(dispatcher) {
            val model = viewModel()
            model.add(listOf("a", "b"))
            advanceUntilIdle()

            model.replace(1, "z")
            advanceUntilIdle()

            assertEquals(listOf("a", "z"), model.uris)
        }

    @Test
    fun `the collage stays busy until every queued load is in`() =
        runTest(dispatcher) {
            val model = viewModel()
            model.add(listOf("broken"))
            model.add(listOf("a", "b"))
            advanceUntilIdle()

            assertFalse(model.state.value.busy)
            assertTrue(model.state.value.loadFailed)
            assertEquals(listOf("a", "b"), model.uris)
        }

    @Test
    fun `a double tap sends one job and locks the collage`() =
        runTest(dispatcher) {
            val model = viewModel()
            model.add(listOf("a", "b"))
            advanceUntilIdle()

            model.print()
            model.print()
            model.edit { it.swap(0, 1) }
            advanceUntilIdle()

            assertEquals(1, repo.printed.size)
            assertEquals(listOf("a", "b"), model.uris)
        }
}
