package com.blackout.communications.ui.chats

import com.blackout.communications.chats.ChatMessage
import org.junit.Assert.assertEquals
import org.junit.Test

class StatusLabelTest {
    @Test
    fun yourTextsShowAPlainStatusWord() {
        assertEquals("Sending…", statusLabel(ChatMessage.Status.Sending, "2:14 PM"))
        assertEquals("Sent · 2:14 PM", statusLabel(ChatMessage.Status.Sent, "2:14 PM"))
        assertEquals("Delivered · 2:14 PM", statusLabel(ChatMessage.Status.Delivered, "2:14 PM"))
        assertEquals("Failed — tap to retry", statusLabel(ChatMessage.Status.Failed, "2:14 PM"))
    }
}
