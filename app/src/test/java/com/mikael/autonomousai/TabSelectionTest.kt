package com.mikael.autonomousai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class TabSelectionTest {
    @Test
    fun validIndexIsPreserved() {
        assertEquals(2, TabSelection.normalize(2, 4))
    }

    @Test
    fun negativeIndexSelectsFirstTab() {
        assertEquals(0, TabSelection.normalize(-1, 4))
    }

    @Test
    fun oversizedIndexSelectsLastTab() {
        assertEquals(3, TabSelection.normalize(99, 4))
    }

    @Test
    fun zeroTabsIsRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            TabSelection.normalize(0, 0)
        }
    }
}
