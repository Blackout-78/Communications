package com.blackout.communications.ui.search

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchMatchTest {
    @Test
    fun namesMatchInAnyLetterCase() {
        assertTrue(matchesSearch("ale", "Alex Rivera"))
        assertFalse(matchesSearch("zed", "Alex Rivera"))
        assertFalse(matchesSearch("  ", "Alex Rivera"))
    }

    @Test
    fun numbersMatchWhateverTheFormat() {
        assertTrue(matchesSearch("555-0147", "+16025550147"))
        assertTrue(matchesSearch("(602) 555", "6025550147"))
        assertFalse(matchesSearch("12", "6025550147")) // too short to count as a number
    }
}
