package com.blackout.communications.chats

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar

class QuickTimesTest {
    private fun day(dow: Int, hour: Int): Calendar = Calendar.getInstance().apply {
        set(2026, Calendar.DECEMBER, 13, hour, 0, 0) // Sunday 13 Dec 2026
        set(Calendar.MILLISECOND, 0)
        while (get(Calendar.DAY_OF_WEEK) != dow) add(Calendar.DAY_OF_YEAR, 1)
    }

    @Test
    fun afternoonOffersTonightTomorrowAndMonday() {
        val labels = quickTimes(day(Calendar.WEDNESDAY, 14)).map { it.first }
        assertEquals(listOf("Later today · 6:00 PM", "Tomorrow · 7:00 AM", "Monday · 7:00 AM"), labels)
    }

    @Test
    fun lateEveningOffersOneHourAndSundaySkipsMondayAsItIsTomorrow() {
        val labels = quickTimes(day(Calendar.SUNDAY, 20)).map { it.first }
        assertEquals(listOf("In 1 hour", "Tomorrow · 7:00 AM"), labels)
    }

    @Test
    fun mondayPointsAtNextWeek() {
        val now = day(Calendar.MONDAY, 9)
        val monday = quickTimes(now).last().second
        val c = Calendar.getInstance().apply { timeInMillis = monday }
        assertEquals(Calendar.MONDAY, c.get(Calendar.DAY_OF_WEEK))
        assertEquals(6 * 24 + 22, ((monday - now.timeInMillis) / (60 * 60 * 1000)).toInt()) // next week's Monday, 7 AM
    }
}
