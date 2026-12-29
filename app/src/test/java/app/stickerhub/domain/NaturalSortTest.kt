package app.stickerhub.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class NaturalSortTest {

    @Test
    fun sortsNumbersNaturallyAndCaseInsensitively() {
        val input = listOf("img10.png", "img2.png", "IMG1.png", "img20.png", "img02.png")
        val sorted = input.sortedWith(NaturalSort)
        assertEquals(listOf("IMG1.png", "img2.png", "img02.png", "img10.png", "img20.png"), sorted)
    }

    @Test
    fun handlesHugeNumbersWithoutOverflow() {
        val input = listOf("a999999999999999999999999.png", "a1000000000000000000000000.png")
        val sorted = input.sortedWith(NaturalSort)
        assertEquals(
            listOf("a999999999999999999999999.png", "a1000000000000000000000000.png"),
            sorted
        )
    }
}
