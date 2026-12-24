package com.blackout.communications.ui.chats

import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.blackout.communications.chats.MessageAction
import com.blackout.communications.chats.messageActions
import com.blackout.communications.cleanPhoneNumber
import com.blackout.communications.ui.theme.AppColors
import kotlinx.coroutines.delay

/** One-tap buttons under a received text: copy a code, copy or call a number, copy or open a link. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MessageActionButtons(body: String, onDial: (String) -> Unit) {
    val actions = remember(body) { messageActions(body).take(4) }
    if (actions.isEmpty()) return
    val uris = LocalUriHandler.current
    val context = LocalContext.current
    val codes = actions.filterIsInstance<MessageAction.Code>()
    val manyNumbers = actions.count { it is MessageAction.Number } > 1
    val manyLinks = actions.count { it is MessageAction.Link } > 1
    FlowRow(Modifier.widthIn(max = 300.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        actions.forEach { a ->
            when (a) {
                is MessageAction.Code -> CopyButton("Copy code ${a.value}", a.value)
                is MessageAction.Number -> {
                    val which = if (manyNumbers) " ${a.value}" else ""
                    CopyButton("Copy number$which", a.value)
                    ActionButton("Call number$which") { onDial(cleanPhoneNumber(a.value) ?: a.value) }
                }
                is MessageAction.Link -> {
                    val url = if (a.value.startsWith("http", true)) a.value else "https://${a.value}"
                    val which = if (manyLinks) " " + url.substringAfter("://").substringBefore('/') else ""
                    CopyButton("Copy link$which", a.value)
                    ActionButton("Open link$which") {
                        runCatching { uris.openUri(url) }
                            .onFailure { Toast.makeText(context, "No app can open this link", Toast.LENGTH_SHORT).show() }
                    }
                }
            }
        }
        if (codes.size > 1) CopyButton("Copy all", codes.joinToString(" ") { it.value })
    }
}

@Composable
private fun CopyButton(label: String, value: String) {
    val context = LocalContext.current
    var copied by remember { mutableStateOf(false) }
    if (copied) LaunchedEffect(Unit) { delay(1500); copied = false }
    ActionButton(if (copied) "Copied" else label) {
        context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("message", value))
        copied = true
    }
}

@Composable
private fun ActionButton(label: String, onClick: () -> Unit) {
    Box(
        Modifier.clip(RoundedCornerShape(24.dp)).background(AppColors.Card).clickable(onClick = onClick)
            .heightIn(min = 48.dp).padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) { Text(label, color = AppColors.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis) }
}
