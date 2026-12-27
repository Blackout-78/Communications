package com.blackout.communications.chats

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.os.Build
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.app.RemoteInput
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.blackout.communications.CommunicationsApp
import com.blackout.communications.MainActivity
import com.blackout.communications.R
import com.blackout.communications.data.ContactWithNumbers
import com.blackout.communications.data.displayName
import com.blackout.communications.ui.theme.AppColors
import androidx.compose.ui.graphics.toArgb
import kotlinx.coroutines.launch

/**
 * Message notifications: the pop-down banner. It drops from the top over any app; reply, mark as read
 * or open the chat from it. Pull its handle down for the last 3 texts; swipe it up to dismiss.
 */

object MessageNotifications {
    // Android keeps a channel's sound and vibration as first created, so changes need a new channel id.
    const val CHANNEL = "messages_v3"
    private const val OLD_CHANNEL = "messages"
    private const val OLD_CHANNEL_V2 = "messages_v2"
    const val EXTRA_THREAD = "thread_id"
    const val KEY_REPLY = "reply"

    /** New texts: sound, vibration, pop-up banner. The lock screen shows only "New message". */
    private fun channel(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.deleteNotificationChannel(OLD_CHANNEL)
        nm.deleteNotificationChannel(OLD_CHANNEL_V2)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Messages", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "New texts and picture messages"
                setSound(
                    android.provider.Settings.System.DEFAULT_NOTIFICATION_URI,
                    android.media.AudioAttributes.Builder()
                        .setUsage(android.media.AudioAttributes.USAGE_NOTIFICATION_COMMUNICATION_INSTANT)
                        .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build(),
                )
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 250, 150, 250)
                enableLights(true)
                lockscreenVisibility = android.app.Notification.VISIBILITY_PRIVATE
                setShowBadge(true)
            },
        )
    }

    /**
     * Alerts you to a new message. Uses the full notification (reply, bubble) when it can be built,
     * and otherwise a plain one built from the message itself, so a new message never arrives silently.
     * Muted and on-screen conversations are skipped on purpose.
     */
    suspend fun showFor(app: CommunicationsApp, threadId: Long?, address: String, body: String, textOnly: Boolean = false) {
        val handled = try {
            threadId != null && showFull(app, threadId, if (textOnly) address else null)
        } catch (e: Exception) {
            false
        }
        if (!handled) showSimple(app, threadId, address, body)
    }

    /** A plain notification with sound and buzz, used if the full one can't be built. */
    private suspend fun showSimple(app: CommunicationsApp, threadId: Long?, address: String, body: String) {
        runCatching {
            channel(app)
            val title = runCatching { app.contacts.findByNumber(address)?.contact?.displayName }.getOrNull()?.ifBlank { null } ?: address
            val open = if (threadId != null) {
                Intent(app, MainActivity::class.java).setAction(MainActivity.ACTION_OPEN_THREAD).putExtra(EXTRA_THREAD, threadId)
            } else {
                Intent(app, MainActivity::class.java)
            }
            val id = threadId?.toInt() ?: address.hashCode()
            val code = popUpCode(listOf(BannerLine(body, 0, mine = false)))
            val builder = NotificationCompat.Builder(app, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_message)
                .setContentTitle(title)
                .setContentText(body.ifBlank { "Photo" })
                .setStyle(NotificationCompat.BigTextStyle().bigText(body.ifBlank { "Photo" }))
                .setCategory(NotificationCompat.CATEGORY_MESSAGE)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setPublicVersion(publicVersion(app))
                .setDefaults(NotificationCompat.DEFAULT_ALL)
                .setAutoCancel(true)
                .setContentIntent(PendingIntent.getActivity(app, id, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
                .setAllowSystemGeneratedContextualActions(code == null)
            code?.let { builder.addAction(copyCodeAction(app, id, threadId ?: -1, it)) }
            NotificationManagerCompat.from(app).notify(id, builder.build())
        }
    }

    /** What the lock screen shows instead of the sender and text. */
    private fun publicVersion(context: Context) =
        NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_message)
            .setContentTitle("New message")
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .build()

    /** A notification about a problem with an incoming message (for example, a picture message that didn't download). */
    fun alert(context: Context, id: Int, title: String, text: String) {
        runCatching {
            channel(context)
            val open = Intent(context, MainActivity::class.java).setAction(MainActivity.ACTION_OPEN_TAB).putExtra(MainActivity.EXTRA_TAB, "Chats")
            val n = NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_message)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setCategory(NotificationCompat.CATEGORY_MESSAGE)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setDefaults(NotificationCompat.DEFAULT_ALL)
                .setAutoCancel(true)
                .setContentIntent(PendingIntent.getActivity(context, id, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
                .build()
            NotificationManagerCompat.from(context).notify(id, n)
        }
    }

    /** True if the notification was shown or skipped on purpose; false if it couldn't be built. */
    private suspend fun showFull(app: CommunicationsApp, threadId: Long, textFrom: String? = null): Boolean {
        if (app.chatPrefs.isMuted(threadId)) return true
        if (ChatsState.openThread == threadId) return true // You're looking at it.
        channel(app)
        // Fast path for a plain text: two small queries instead of loading every thread and message.
        val quick = if (textFrom != null) MessageStore.recentTexts(app, threadId) else emptyList()
        val thread = if (quick.isNotEmpty()) null else MessageStore.threads(app).firstOrNull { it.id == threadId } ?: return false
        val address = (if (quick.isNotEmpty()) textFrom else thread?.addresses?.firstOrNull()) ?: return false
        val contact = app.contacts.findByNumber(address)
        val title = contact?.contact?.displayName?.ifBlank { null } ?: address
        // Pop-down banner: shows the newest text; pull its handle down to see the last 3, both ways.
        val lines = if (quick.isNotEmpty()) quick
        else BannerLine.newest(MessageStore.messages(app, threadId).map { BannerLine(it.body, it.date, it.outgoing) })
        if (lines.none { !it.mine }) return false

        val icon = IconCompat.createWithBitmap(avatarBitmap(title, contact))
        val sender = Person.Builder().setName(title).setKey(address).setIcon(icon).setImportant(contact != null).build()
        val me = Person.Builder().setName("You").build()
        val style = NotificationCompat.MessagingStyle(me)
        lines.forEach { m -> style.addMessage(m.body.ifBlank { "Photo" }, m.date, if (m.mine) null else sender) }

        // A shortcut for the conversation keeps it in the phone's Conversations section.
        val shortcutId = "thread_$threadId"
        val open = Intent(app, MainActivity::class.java).setAction(MainActivity.ACTION_OPEN_THREAD).putExtra(EXTRA_THREAD, threadId)
        runCatching {
            ShortcutManagerCompat.pushDynamicShortcut(
                app,
                ShortcutInfoCompat.Builder(app, shortcutId)
                    .setShortLabel(title)
                    .setLongLived(true)
                    .setPerson(sender)
                    .setIcon(icon)
                    .setIntent(open)
                    .setCategories(setOf("com.blackout.communications.category.CONVERSATION"))
                    .build(),
            )
        }

        val contentIntent = PendingIntent.getActivity(app, threadId.toInt(), open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val reply = NotificationCompat.Action.Builder(
            0, "Reply",
            PendingIntent.getBroadcast(
                app, threadId.toInt(),
                Intent(app, MessageActionReceiver::class.java).setAction(MessageActionReceiver.REPLY).putExtra(EXTRA_THREAD, threadId),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
            ),
        ).addRemoteInput(RemoteInput.Builder(KEY_REPLY).setLabel("Reply").build())
            .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_REPLY)
            .setShowsUserInterface(false)
            .build()
        val markRead = NotificationCompat.Action.Builder(
            0, "Mark as read",
            PendingIntent.getBroadcast(
                app, threadId.toInt() + 1_000_000,
                Intent(app, MessageActionReceiver::class.java).setAction(MessageActionReceiver.MARK_READ).putExtra(EXTRA_THREAD, threadId),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            ),
        ).setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_MARK_AS_READ).setShowsUserInterface(false).build()
        val openChat = NotificationCompat.Action.Builder(0, "Open chat", contentIntent).build()

        // A text with a code gets "Copy 123456". Android shows three buttons, so it takes "Open chat"'s
        // place; tapping the pop-up still opens the chat.
        val code = popUpCode(lines)
        val copyCode = code?.let { copyCodeAction(app, threadId.toInt(), threadId, it) }

        val builder = NotificationCompat.Builder(app, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_message)
            .setStyle(style)
            .setShortcutId(shortcutId)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setContentIntent(contentIntent)
            .setAutoCancel(true)
            .setNumber(thread?.unread ?: lines.count { !it.mine })
            // The phone's own suggested buttons are left off a code text, so ours is the only copy button.
            .setAllowSystemGeneratedContextualActions(code == null)
            .setColor(AppColors.Accent.toArgb())
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE) // sender and text stay off the lock screen
            .setPublicVersion(publicVersion(app))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL) // sound and buzz on older Android versions
            .setOnlyAlertOnce(false) // every new text makes a sound, even if the chat already had a notification

        listOfNotNull(copyCode, reply, markRead, openChat.takeIf { copyCode == null }).forEach { builder.addAction(it) }

        try {
            NotificationManagerCompat.from(app).notify(threadId.toInt(), builder.build())
        } catch (e: SecurityException) {
            // Notifications not allowed.
        }
        return true
    }

    /** The pop-up's "Copy 123456" button. */
    private fun copyCodeAction(context: Context, id: Int, threadId: Long, code: String) =
        NotificationCompat.Action.Builder(
            0, "Copy $code",
            PendingIntent.getBroadcast(
                context, id + 2_000_000,
                Intent(context, MessageActionReceiver::class.java).setAction(MessageActionReceiver.COPY_CODE)
                    .putExtra(EXTRA_THREAD, threadId).putExtra(MessageActionReceiver.EXTRA_CODE, code),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            ),
        ).setShowsUserInterface(false).build()

    fun cancel(context: Context, threadId: Long) = NotificationManagerCompat.from(context).cancel(threadId.toInt())

    /**
     * Clears a chat's notification after you've read it, unless it's showing as a bubble:
     * Android closes a bubble when its notification is cleared.
     */
    fun cancelUnlessBubble(context: Context, threadId: Long) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val active = context.getSystemService(NotificationManager::class.java).activeNotifications
            val bubbled = active.any { it.id == threadId.toInt() && (it.notification.flags and android.app.Notification.FLAG_BUBBLE) != 0 }
            if (bubbled) return
        }
        cancel(context, threadId)
    }

    /** The contact's picture, or a colored circle with their first letter. */
    fun avatarBitmap(name: String, contact: ContactWithNumbers?): Bitmap {
        val size = 192
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val clip = Path().apply { addCircle(size / 2f, size / 2f, size / 2f, Path.Direction.CW) }
        canvas.clipPath(clip)
        val photo = contact?.contact?.photoPath?.let { BitmapFactory.decodeFile(it) }
        if (photo != null) {
            val scale = maxOf(size.toFloat() / photo.width, size.toFloat() / photo.height)
            canvas.save()
            canvas.translate((size - photo.width * scale) / 2, (size - photo.height * scale) / 2)
            canvas.scale(scale, scale)
            canvas.drawBitmap(photo, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG))
            canvas.restore()
        } else {
            val palette = AppColors.AvatarPalette
            canvas.drawColor(palette[Math.floorMod(name.hashCode(), palette.size)].toArgb())
            val letter = name.firstOrNull { it.isLetter() }?.uppercaseChar()?.toString() ?: "#"
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.WHITE; textSize = size * 0.45f; textAlign = Paint.Align.CENTER
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            canvas.drawText(letter, size / 2f, size / 2f - (p.descent() + p.ascent()) / 2, p)
        }
        return out
    }
}

/** Reply and Mark as read buttons on message notifications. */
class MessageActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val threadId = intent.getLongExtra(MessageNotifications.EXTRA_THREAD, -1)
        if (threadId < 0 && intent.action != COPY_CODE) return
        when (intent.action) {
            REPLY -> {
                val text = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(MessageNotifications.KEY_REPLY)?.toString()
                // The number comes from the conversation itself, never from the intent, so another
                // app cannot redirect a reply to a different number.
                val pending = goAsync()
                Messenger.scope.launch {
                    try {
                        val address = MessageStore.threads(context).firstOrNull { it.id == threadId }?.addresses?.firstOrNull()
                        if (!text.isNullOrBlank() && address != null) Messenger.sendText(context, address, text, threadId)
                        MessageStore.markRead(context, threadId)
                        MessageNotifications.cancel(context, threadId)
                    } finally {
                        pending.finish()
                    }
                }
            }
            MARK_READ -> markRead(context, threadId)
            COPY_CODE -> {
                val code = intent.getStringExtra(EXTRA_CODE) ?: return
                context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("code", code))
                // Android 13 and newer shows its own "copied" note.
                if (Build.VERSION.SDK_INT < 33) Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun markRead(context: Context, threadId: Long) {
        val pending = goAsync()
        Messenger.scope.launch {
            MessageStore.markRead(context, threadId)
            MessageNotifications.cancel(context, threadId)
            pending.finish()
        }
    }

    companion object {
        const val REPLY = "com.blackout.communications.REPLY"
        const val MARK_READ = "com.blackout.communications.MARK_READ"
        const val COPY_CODE = "com.blackout.communications.COPY_CODE"
        const val EXTRA_CODE = "code"
    }
}

/** Which conversation is on screen right now (app in front), so it doesn't notify. */
object ChatsState {
    @Volatile var openThread: Long? = null
}
