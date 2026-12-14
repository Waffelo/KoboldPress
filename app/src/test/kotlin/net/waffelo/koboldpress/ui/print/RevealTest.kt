package net.waffelo.koboldpress.ui.print

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RevealTest {
    private fun run(
        from: Float,
        reported: Float,
        seconds: Int,
    ) = (1..seconds * 10).fold(from) { shown, _ -> advance(shown, reported, 0.1f) }

    @Test
    fun `creeps on but never passes the next step the printer has not reported`() {
        val shown = run(0.25f, 0.25f, 120)

        assertTrue(shown > 0.4f)
        assertTrue(shown < 0.5f)
    }

    @Test
    fun `catches up quickly with a step that came early`() {
        val shown = run(0.1f, 0.75f, 2)

        assertTrue(shown >= 0.75f)
    }

    @Test
    fun `runs to the end once the printer reports all of it`() {
        assertEquals(1f, run(0.75f, 1f, 3))
    }

    @Test
    fun `the sheet stays inside at first and comes fully out only when done`() {
        assertEquals(0f, sheetOut(0.5f, done = false))
        assertTrue(sheetOut(1f, done = false) < 1f)
        assertEquals(1f, sheetOut(1f, done = true))
    }
}
