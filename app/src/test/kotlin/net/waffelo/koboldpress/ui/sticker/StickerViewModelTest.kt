package net.waffelo.koboldpress.ui.sticker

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
import net.waffelo.koboldpress.document.raster.Raster
import net.waffelo.koboldpress.document.sticker.Sticker
import net.waffelo.koboldpress.ui.collage.CollagePhoto
import net.waffelo.koboldpress.ui.printer.FakeRepository
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

private data class FakePhoto(
    val uri: String,
) : CollagePhoto

private class FakePhotos : StickerPhotos {
    var calibrationPages = 0

    override fun load(uri: String): CollagePhoto = if (uri == "broken") error("broken") else FakePhoto(uri)

    override fun typeface(): Typeface = error("not used")

    override fun page(
        sticker: Sticker<CollagePhoto>,
        offsetX: Float,
        offsetY: Float,
    ) = Raster(1280, 1920)

    override fun calibrationPage(): Raster {
        calibrationPages++
        return Raster(1280, 1920)
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class StickerViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val repo = FakeRepository().apply { saved.value = SavedPrinter("11:22:33:44:55:66", "Canon") }
    private val photos = FakePhotos()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.viewModel() = StickerViewModel(repo, photos, dispatcher).also { advanceUntilIdle() }

    @Test
    fun `a photo goes on the selected circle and a broken one is reported`() =
        runTest(dispatcher) {
            val model = viewModel()
            model.select(1)
            model.pick("a")
            advanceUntilIdle()
            assertNotNull(
                model.state.value.sticker.faces[1]
                    .photo,
            )
            assertEquals(
                null,
                model.state.value.sticker.faces[0]
                    .photo,
            )
            model.pick("broken")
            advanceUntilIdle()
            assertTrue(model.state.value.loadFailed)
        }

    @Test
    fun `an empty sticker cannot be printed`() =
        runTest(dispatcher) {
            val model = viewModel()
            assertFalse(model.state.value.canPrint)
            model.print()
            advanceUntilIdle()
            assertEquals(0, repo.printed.size)
            model.edit { it.copy(text = "Hi") }
            advanceUntilIdle()
            assertTrue(model.state.value.canPrint)
        }

    @Test
    fun `use on both copies the selected circle`() =
        runTest(dispatcher) {
            val model = viewModel()
            model.edit { it.copy(text = "Hi") }
            advanceUntilIdle()
            model.useOnBoth()
            advanceUntilIdle()
            assertEquals(
                listOf("Hi", "Hi"),
                model.state.value.sticker.faces
                    .map { it.text },
            )
        }

    @Test
    fun `zoom and pan stay within range`() =
        runTest(dispatcher) {
            val model = viewModel()
            model.transform(5f, -5f, 100f)
            advanceUntilIdle()
            val face = model.state.value.face
            assertEquals(6f, face.zoom)
            assertEquals(1f, face.panX)
            assertEquals(-1f, face.panY)
            model.transform(0f, 0f, 0.001f)
            advanceUntilIdle()
            assertEquals(1f, model.state.value.face.zoom)
        }

    @Test
    fun `nudging saves the offset for the printer in tenths of a millimetre`() =
        runTest(dispatcher) {
            val model = viewModel()
            model.nudge(3, -2)
            advanceUntilIdle()
            assertEquals(0.3f, repo.saved.value?.stickerOffsetXmm)
            assertEquals(-0.2f, repo.saved.value?.stickerOffsetYmm)
        }

    @Test
    fun `the calibration sheet prints the calibration page`() =
        runTest(dispatcher) {
            val model = viewModel()
            model.printCalibration()
            advanceUntilIdle()
            assertEquals(1, photos.calibrationPages)
            assertEquals(1, repo.printed.size)
        }
}
