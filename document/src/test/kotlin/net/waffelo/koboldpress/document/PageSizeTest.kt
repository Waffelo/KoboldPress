package net.waffelo.koboldpress.document

import kotlin.test.Test
import kotlin.test.assertEquals

class PageSizeTest {
    @Test
    fun pageIsTwoByThreeInches() {
        assertEquals(50.8, PageSize.WIDTH_MM)
        assertEquals(76.2, PageSize.HEIGHT_MM)
        assertEquals(2.0 / 3.0, PageSize.WIDTH_MM / PageSize.HEIGHT_MM, 1e-9)
    }
}
