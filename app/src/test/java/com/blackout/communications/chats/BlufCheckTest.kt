package com.blackout.communications.chats

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BlufCheckTest {
    @Test
    fun shortTextsPassStraightThrough() {
        assertTrue(BlufCheck.check("ok").passed)
        assertTrue(BlufCheck.check("On my way").passed)
    }

    @Test
    fun bottomLineBuriedInTheMiddleIsFlaggedAndMovedFirst() {
        val r = BlufCheck.check("Work ran late so I'm leaving now, I'll be there at 7, save me a seat")
        assertTrue(BlufCheck.NOT_FIRST in r.flags)
        val lines = r.suggestion.lines()
        assertEquals("Bottom line: I'll be there at 7.", lines.first())
        assertEquals("Details: Work ran late, I'm leaving now.", lines[1])
        assertEquals("Ask: Save me a seat?", lines.last())
    }

    @Test
    fun noQuestionOrRequestIsFlagged() {
        val r = BlufCheck.check("Traffic was bad today. I'll be home at 6 tonight.")
        assertTrue(BlufCheck.NO_ASK in r.flags)
    }

    @Test
    fun bottomLineFirstWithAnAskPasses() {
        assertTrue(BlufCheck.check("I'll be there at 7. Work ran late. Can you save me a seat?").passed)
    }

    @Test
    fun keepsYourOwnWords() {
        val r = BlufCheck.check("Traffic was bad, I'll be home at 6, can you start dinner")
        listOf("Traffic was bad", "home at 6", "start dinner").forEach { assertTrue(it, r.suggestion.contains(it, ignoreCase = true)) }
    }
}
