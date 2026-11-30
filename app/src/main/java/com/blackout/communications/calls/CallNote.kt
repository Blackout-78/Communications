package com.blackout.communications.calls

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import com.blackout.communications.ui.contacts.formatNumber
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** The note you type during a call, and the hand-off to the Notes app when the call ends. */
object CallNote {
    /** "30 NOV 2026 · 1:04 PM": military date, normal clock time. */
    fun stamp(ms: Long): String {
        val date = SimpleDateFormat("dd MMM yyyy", Locale.US).format(Date(ms)).uppercase(Locale.US)
        return date + " · " + SimpleDateFormat("h:mm a", Locale.US).format(Date(ms))
    }

    private fun length(sec: Long): String =
        if (sec >= 3600) "%d:%02d:%02d".format(sec / 3600, sec % 3600 / 60, sec % 60) else "%02d:%02d".format(sec / 60, sec % 60)

    /** Opens a new note in the Notes app. False if Notes is not installed. */
    fun openInNotes(context: Context, name: String, number: String, startMs: Long, endMs: Long, text: String): Boolean {
        val body = buildString {
            if (number.isNotBlank() && number != name) appendLine(formatNumber(number))
            appendLine(stamp(startMs))
            appendLine("Length " + length(maxOf(0L, (endMs - startMs) / 1000)))
            appendLine()
            append(text.trim())
        }
        val intent = Intent("com.blackout.notes.action.NEW_NOTE")
            .setPackage("com.blackout.notes")
            .putExtra(Intent.EXTRA_SUBJECT, "Call with $name")
            .putExtra(Intent.EXTRA_TEXT, body)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try { context.startActivity(intent); true } catch (e: ActivityNotFoundException) { false }
    }
}
