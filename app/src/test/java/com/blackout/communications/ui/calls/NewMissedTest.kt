package com.blackout.communications.ui.calls

import org.junit.Assert.assertEquals
import org.junit.Test

class NewMissedTest {
    @Test
    fun onlyMissedCallsAfterYouLastLookedCount() {
        val calls = listOf(
            CallType.Missed to 5_000L,
            CallType.Incoming to 6_000L,
            CallType.Missed to 1_000L, // before you last opened Calls
            CallType.Missed to 7_000L,
        )
        assertEquals(2, newMissedCount(calls, seenAt = 2_000L))
        assertEquals(0, newMissedCount(calls, seenAt = 8_000L))
    }
}
