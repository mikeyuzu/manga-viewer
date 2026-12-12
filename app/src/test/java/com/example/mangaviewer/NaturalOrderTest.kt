package com.example.mangaviewer

import org.junit.Assert.assertEquals
import org.junit.Test

class NaturalOrderTest {
    private fun assertSorted(vararg expected: String) {
        assertEquals(expected.toList(), expected.reversed().sortedWith(NaturalOrder))
    }

    @Test
    fun numbersAreComparedByValue() = assertSorted("1.jpg", "2.jpg", "10.jpg")

    @Test
    fun episodeFolders() = assertSorted("第1話", "第２話", "第10話", "第100話")

    @Test
    fun zeroPaddedAndPrefixed() = assertSorted("p001.jpg", "p002.JPEG", "p010.jpg")
}
