package com.blackout.communications.chats

import org.junit.Assert.assertEquals
import org.junit.Test

class BannerLineTest {
    @Test
    fun pullDownShowsTheLastThreeTextsBothWaysOldestFirst() {
        val texts = listOf(
            BannerLine("Running late, be there in 10.", 5_000, mine = false),
            BannerLine("Morning", 1_000, mine = false),
            BannerLine("Leaving now", 4_000, mine = true),
            BannerLine("Are you off yet?", 3_000, mine = false),
            BannerLine("Hi", 2_000, mine = true),
        )
        val shown = BannerLine.newest(texts)
        assertEquals(3, BannerLine.SHOWN)
        assertEquals(listOf("Are you off yet?", "Leaving now", "Running late, be there in 10."), shown.map { it.body })
        assertEquals(listOf(false, true, false), shown.map { it.mine })
    }

    @Test
    fun fewerThanThreeTextsShowsWhatThereIs() {
        val one = listOf(BannerLine("Hey", 1, mine = false))
        assertEquals(one, BannerLine.newest(one))
    }
}
