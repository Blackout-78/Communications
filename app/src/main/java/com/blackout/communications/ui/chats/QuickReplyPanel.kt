package com.blackout.communications.ui.chats

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.blackout.communications.chats.QuickReplies
import com.blackout.communications.ui.components.WordButton
import com.blackout.communications.ui.theme.AppColors

/** True while the box is empty or still holds a quick reply, so a reply can never write over your own words. */
private fun boxIsFree(text: String, replies: List<String>) =
    text.isBlank() || text in replies || replies.any { r -> QuickReplies.asksTime(r) && QuickReplies.times.any { QuickReplies.withTime(r, it) == text } }

/** The "Quick Response" button, in the row under the message bar. It opens [QuickReplyPanel]. */
@Composable
fun QuickReplyButton(text: String, onClick: () -> Unit) {
    val context = LocalContext.current
    val replies = remember { QuickReplies.decode(context.getSharedPreferences("quick_replies", Context.MODE_PRIVATE).getString("list", null)) }
    if (boxIsFree(text, replies)) WordButton("Quick Response", icon = Icons.AutoMirrored.Outlined.Chat, onClick = onClick)
}

/** The replies, shown above the message bar only after the button is tapped. */
@Composable
fun QuickReplyPanel(text: String, open: Boolean, onClose: () -> Unit, onFill: (String) -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("quick_replies", Context.MODE_PRIVATE) }
    var replies by remember { mutableStateOf(QuickReplies.decode(prefs.getString("list", null))) }
    var timeFor by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf(false) }

    fun close() { onClose(); timeFor = null }
    fun fill(words: String) { onFill(words); close() }

    if (open && boxIsFree(text, replies)) {
        BackHandler { close() }
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            val asking = timeFor
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (asking == null) "Quick Response" else "${asking.removeSuffix("…").removeSuffix("...").trim()} what time?",
                    color = AppColors.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f),
                )
                WordButton("Close", icon = Icons.Filled.Close) { close() }
            }
            if (asking != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    QuickReplies.times.forEach { time ->
                        val filled = QuickReplies.withTime(asking, time)
                        Pill(time, Modifier.weight(1f), selected = text == filled) { fill(filled) }
                    }
                    Pill("Back", Modifier.weight(1f)) { timeFor = null }
                }
            } else {
                replies.chunked(3).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        row.forEach { reply ->
                            Pill(reply, Modifier.weight(1f), selected = text == reply) {
                                if (QuickReplies.asksTime(reply)) timeFor = reply else fill(reply)
                            }
                        }
                        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
                WordButton("Edit replies", Modifier.fillMaxWidth(), icon = Icons.Outlined.Edit) { editing = true }
            }
        }
    }

    if (editing) EditRepliesDialog(replies, onDismiss = { editing = false }) { changed ->
        replies = QuickReplies.clean(changed)
        prefs.edit().putString("list", QuickReplies.encode(changed)).apply()
        editing = false
    }
}

@Composable
private fun Pill(label: String, modifier: Modifier, selected: Boolean = false, onClick: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Box(
        modifier.clip(shape).background(if (selected) AppColors.Accent else AppColors.Card)
            .border(1.dp, AppColors.AccentInk.copy(alpha = 0.5f), shape)
            .clickable(role = Role.Button, onClick = onClick).heightIn(min = 36.dp).padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = if (selected) AppColors.onColor(AppColors.Accent) else AppColors.Text,
            fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun EditRepliesDialog(current: List<String>, onDismiss: () -> Unit, onSave: (List<String>) -> Unit) {
    val rows = remember { mutableStateListOf<String>().apply { addAll(current) } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit replies") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("End a reply with … to pick a time.", color = AppColors.SubText, fontSize = 13.sp)
                rows.forEachIndexed { i, value ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(value = value, onValueChange = { rows[i] = it }, singleLine = true, modifier = Modifier.weight(1f))
                        TextButton(onClick = { rows.removeAt(i) }) { Text("Remove", color = AppColors.Missed) }
                    }
                }
                if (rows.size < QuickReplies.MAX) TextButton(onClick = { rows.add("") }) { Text("Add reply", color = AppColors.AccentInk) }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(rows.toList()) }) { Text("Save replies", color = AppColors.AccentInk) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
