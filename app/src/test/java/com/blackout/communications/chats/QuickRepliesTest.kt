package com.blackout.communications.chats

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QuickRepliesTest {
    @Test fun startsWithTheSixApprovedReplies() {
        assertEquals(listOf("On my way", "See you at…", "2 minutes", "Running late", "Call me", "Got it"), QuickReplies.decode(null))
    }

    @Test fun onlyRepliesEndingInDotsAskForATime() {
        assertTrue(QuickReplies.asksTime("See you at…"))
        assertTrue(QuickReplies.asksTime("Home by..."))
        assertFalse(QuickReplies.asksTime("Got it"))
        assertEquals("See you at 5", QuickReplies.withTime("See you at…", "5"))
    }

    @Test fun savingDropsBlanksAndKeepsAnEmptyListEmpty() {
        assertEquals(listOf("Yes"), QuickReplies.decode(QuickReplies.encode(listOf("  Yes ", "", "  "))))
        assertEquals(emptyList<String>(), QuickReplies.decode(QuickReplies.encode(emptyList())))
        assertEquals(QuickReplies.MAX, QuickReplies.clean(List(20) { "r$it" }).size)
    }
}
