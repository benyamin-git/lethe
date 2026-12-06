package dev.benyamin.lethe.ui.library

import org.junit.Assert.assertEquals
import org.junit.Test

class LibraryGreetingTest {

    @Test
    fun mapsHoursToGreetings() {
        assertEquals("Good night", greetingFor(0))
        assertEquals("Good morning", greetingFor(5))
        assertEquals("Good morning", greetingFor(11))
        assertEquals("Good afternoon", greetingFor(12))
        assertEquals("Good afternoon", greetingFor(17))
        assertEquals("Good evening", greetingFor(18))
        assertEquals("Good evening", greetingFor(22))
        assertEquals("Good night", greetingFor(23))
    }
}
