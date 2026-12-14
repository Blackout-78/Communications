package com.blackout.communications.chats

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

/** A text waiting on this phone until its time. */
data class ScheduledText(val id: Long, val threadId: Long, val address: String, val body: String, val at: Long)

/**
 * Texts you scheduled. They stay in this app's private storage (not the phone's message
 * storage) until their time, then send like any text. The phone must be on at that time;
 * one that was missed while the phone was off sends right after it starts.
 */
object ScheduledTexts {
    private const val PREFS = "scheduled_texts"
    private val _all = MutableStateFlow<List<ScheduledText>>(emptyList())
    val all: StateFlow<List<ScheduledText>> = _all
    @Volatile private var loaded = false

    fun load(context: Context) {
        if (loaded) return
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("list", "[]") ?: "[]"
        _all.value = runCatching {
            val a = JSONArray(raw)
            (0 until a.length()).map { i ->
                val o = a.getJSONObject(i)
                ScheduledText(o.getLong("id"), o.getLong("thread"), o.getString("to"), o.getString("body"), o.getLong("at"))
            }
        }.getOrDefault(emptyList())
        loaded = true
    }

    private fun save(context: Context, list: List<ScheduledText>) {
        _all.value = list.sortedBy { it.at }
        val a = JSONArray()
        list.forEach { a.put(JSONObject().put("id", it.id).put("thread", it.threadId).put("to", it.address).put("body", it.body).put("at", it.at)) }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("list", a.toString()).apply()
    }

    fun add(context: Context, threadId: Long, address: String, body: String, at: Long) {
        load(context)
        val t = ScheduledText(System.currentTimeMillis(), threadId, address, body, at)
        save(context, _all.value + t)
        arm(context, t)
    }

    fun remove(context: Context, id: Long) {
        load(context)
        alarmManager(context)?.cancel(pending(context, id))
        save(context, _all.value.filterNot { it.id == id })
    }

    /** Sends it now and takes it off the list. */
    fun sendNow(context: Context, id: Long) {
        load(context)
        val t = _all.value.firstOrNull { it.id == id } ?: return
        remove(context, id)
        Messenger.sendText(context, t.address, t.body, t.threadId)
    }

    /** Sets the alarm for every waiting text (after a restart); ones already due go out now. */
    fun rearmAll(context: Context) {
        load(context)
        val now = System.currentTimeMillis()
        _all.value.forEach { t -> if (t.at <= now) sendNow(context, t.id) else arm(context, t) }
    }

    private fun alarmManager(context: Context) = context.getSystemService(AlarmManager::class.java)

    private fun pending(context: Context, id: Long): PendingIntent = PendingIntent.getBroadcast(
        context, (id % Int.MAX_VALUE).toInt(),
        Intent(context, ScheduledSendReceiver::class.java).setAction(ScheduledSendReceiver.SEND).putExtra("id", id),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun arm(context: Context, t: ScheduledText) {
        val am = alarmManager(context) ?: return
        val exact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()
        if (exact) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t.at, pending(context, t.id))
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t.at, pending(context, t.id))
    }
}

/** Quick picks on the schedule card: label and time. */
internal fun quickTimes(now: Calendar): List<Pair<String, Long>> {
    fun at(daysAhead: Int, hour: Int): Calendar = (now.clone() as Calendar).apply {
        add(Calendar.DAY_OF_YEAR, daysAhead)
        set(Calendar.HOUR_OF_DAY, hour); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }
    val out = ArrayList<Pair<String, Long>>()
    val tonight = at(0, 18)
    if (tonight.after(now)) out += "Later today · 6:00 PM" to tonight.timeInMillis
    else out += "In 1 hour" to (now.timeInMillis + 60 * 60 * 1000)
    out += "Tomorrow · 7:00 AM" to at(1, 7).timeInMillis
    // Next Monday (a full week ahead when today is Monday).
    val daysToMonday = ((Calendar.MONDAY - now.get(Calendar.DAY_OF_WEEK) + 7) % 7).let { if (it == 0) 7 else it }
    if (daysToMonday > 1) out += "Monday · 7:00 AM" to at(daysToMonday, 7).timeInMillis
    return out
}

/** Sends a scheduled text when its alarm rings. Only this app can start it. */
class ScheduledSendReceiver : BroadcastReceiver() {
    companion object { const val SEND = "com.blackout.communications.SCHEDULED_SEND" }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == SEND) ScheduledTexts.sendNow(context.applicationContext, intent.getLongExtra("id", -1))
    }
}

/** Sets the alarms again after the phone restarts or the app updates. */
class ScheduledRestartReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            ScheduledTexts.rearmAll(context.applicationContext)
        }
    }
}
