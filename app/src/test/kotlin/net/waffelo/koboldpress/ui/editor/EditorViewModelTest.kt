package net.waffelo.koboldpress.ui.editor

import android.graphics.Bitmap
import android.graphics.Typeface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import net.waffelo.koboldpress.bluetooth.store.SavedPrinter
import net.waffelo.koboldpress.document.editor.Corner
import net.waffelo.koboldpress.document.editor.Crop
import net.waffelo.koboldpress.document.editor.Document
import net.waffelo.koboldpress.document.editor.ImageLayer
import net.waffelo.koboldpress.document.editor.Photo
import net.waffelo.koboldpress.document.editor.TextStyle
import net.waffelo.koboldpress.document.raster.Raster
import net.waffelo.koboldpress.ui.printer.FakeRepository
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class FakePhotos : EditorPhotos {
    var broken = false

    override fun load(uri: String) = if (uri == "broken") error("broken") else Photo(uri, 100, 150)

    override fun page(document: Document) = if (broken) error("broken") else Raster(1280, 1920)

    override fun bitmap(source: String): Bitmap = error("not in unit tests")

    override fun typeface(font: String): Typeface = error("not in unit tests")

    override fun textAspect(style: TextStyle) = 2f * style.text.length
}

@OptIn(ExperimentalCoroutinesApi::class)
class EditorViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val repo = FakeRepository().apply { saved.value = SavedPrinter("11:22:33:44:55:66", "Canon") }
    private val photos = FakePhotos()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.viewModel(vararg uris: String) =
        EditorViewModel(repo, photos, dispatcher).also {
            it.add(uris.toList())
            advanceUntilIdle()
        }

    private val EditorViewModel.document get() = state.value.document

    private val EditorViewModel.first get() = document.layers.first().transform

    @Test
    fun `added photos become layers, the last one selected, and a broken one is reported`() =
        runTest(dispatcher) {
            val model = viewModel("a", "broken", "b")

            assertEquals(listOf("a", "b"), model.document.layers.map { (it as ImageLayer).source })
            assertEquals(2, model.state.value.selected)
            assertTrue(model.state.value.loadFailed)
        }

    @Test
    fun `a whole gesture is one undo step`() =
        runTest(dispatcher) {
            val model = viewModel("a")
            val start = model.first

            repeat(3) { model.pinch(5f, 0f, 1.1f, 0f) }
            model.endGesture()
            advanceUntilIdle()
            assertTrue(model.first.width > start.width)

            model.undo()
            advanceUntilIdle()
            assertEquals(start, model.first)
            model.redo()
            advanceUntilIdle()
            assertTrue(model.first.width > start.width)
        }

    @Test
    fun `small moves can leave a snapped position`() =
        runTest(dispatcher) {
            val model = viewModel("a")

            repeat(15) { model.pinch(0.3f, 0f, 1f, 0f) }
            advanceUntilIdle()

            assertEquals(29.9f, model.first.cx, 0.01f)
        }

    @Test
    fun `a locked layer ignores gestures and stays when deleted`() =
        runTest(dispatcher) {
            val model = viewModel("a")
            model.edit { it.setLocked(1, true) }
            val start = model.first

            model.pinch(5f, 5f, 2f, 10f)
            model.dragCorner(Corner.BottomRight, 0f, 0f)
            model.endGesture()
            model.edit { it.delete(1) }
            advanceUntilIdle()

            assertEquals(start, model.first)
        }

    @Test
    fun `deleting the selected layer clears the selection`() =
        runTest(dispatcher) {
            val model = viewModel("a")
            model.edit { it.delete(1) }
            advanceUntilIdle()

            assertNull(model.state.value.selected)
        }

    @Test
    fun `a crop only changes the document when applied`() =
        runTest(dispatcher) {
            val model = viewModel("a")
            model.startCrop()
            model.dragCrop(Corner.BottomRight, 0.5f, 0.5f)
            advanceUntilIdle()
            assertEquals(Crop(), (model.document.layers[0] as ImageLayer).crop)

            model.applyCrop()
            advanceUntilIdle()
            assertEquals(Crop(0f, 0f, 0.5f, 0.5f), (model.document.layers[0] as ImageLayer).crop)
            assertNull(model.state.value.crop)
        }

    @Test
    fun `a crop ratio applies to the photo as seen, also when turned`() =
        runTest(dispatcher) {
            val model = viewModel("a")
            model.edit { it.rotate90(1, clockwise = true) }
            model.startCrop()
            model.setCropRatio(2f / 3f)
            model.applyCrop()
            advanceUntilIdle()

            // Turned a quarter, so the layer's height is what is seen as its width.
            assertEquals(2f / 3f, model.first.height / model.first.width, 0.01f)
        }

    @Test
    fun `a second finger carries on from a corner drag`() =
        runTest(dispatcher) {
            val model = viewModel("a")
            model.dragCorner(Corner.BottomRight, 30f, 40f)
            advanceUntilIdle()
            val resized = model.first.width

            model.pinch(0f, 0f, 1f, 0f)
            advanceUntilIdle()

            assertEquals(resized, model.first.width, 0.01f)
        }

    @Test
    fun `a double tap sends one job and the page is locked while printing`() =
        runTest(dispatcher) {
            val model = viewModel("a")
            model.preparePrint()
            advanceUntilIdle()
            assertTrue(model.state.value.canPrint)

            model.print()
            model.print()
            model.edit { it.delete(1) }
            model.undo()
            advanceUntilIdle()

            assertEquals(1, repo.printed.size)
            assertEquals(1, model.document.layers.size)
        }

    @Test
    fun `an edit throws the old preview away, so a stale page cannot be printed`() =
        runTest(dispatcher) {
            val model = viewModel("a")
            model.preparePrint()
            advanceUntilIdle()

            model.edit { it.rotate90(1, clockwise = true) }
            model.print()
            advanceUntilIdle()

            assertEquals(0, repo.printed.size)
        }

    @Test
    fun `a page that cannot be drawn cannot be printed`() =
        runTest(dispatcher) {
            val model = viewModel("a")
            photos.broken = true
            model.preparePrint()
            advanceUntilIdle()

            assertTrue(model.state.value.loadFailed)
            assertFalse(model.state.value.canPrint)
        }

    @Test
    fun `more lines of text keep the letter size`() =
        runTest(dispatcher) {
            val model = viewModel()
            model.addText(TextStyle("ab"))
            advanceUntilIdle()
            val one = model.first

            model.setText(1, TextStyle("ab\ncd"))
            advanceUntilIdle()

            assertEquals(one.height * 2, model.first.height)
        }
}
