package com.blackout.communications.ui.search

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.blackout.communications.CommunicationsApp
import com.blackout.communications.calls.Phone
import com.blackout.communications.data.ContactWithNumbers
import com.blackout.communications.data.displayName
import com.blackout.communications.data.mainNumber
import com.blackout.communications.ui.calls.CallEntry
import com.blackout.communications.ui.calls.CallType
import com.blackout.communications.ui.calls.CallsViewModel
import com.blackout.communications.ui.chats.ChatsViewModel
import com.blackout.communications.ui.chats.ThreadRow
import com.blackout.communications.ui.chats.timeLabel
import com.blackout.communications.ui.components.Avatar
import com.blackout.communications.ui.theme.AppColors

/** True when [query] is in one of [fields] (any letter case), or its digits are in a field's digits. */
internal fun matchesSearch(query: String, vararg fields: String): Boolean {
    val q = query.trim().lowercase()
    if (q.isEmpty()) return false
    val digits = q.filter(Char::isDigit)
    val numberLike = digits.length >= 3 && q.all { it.isDigit() || it in " ()-+." }
    return fields.any { f -> f.lowercase().contains(q) || (numberLike && f.filter(Char::isDigit).contains(digits)) }
}

/** One search for contacts, chats and calls, results grouped by kind. */
@Composable
fun SearchScreen(
    chatsVm: ChatsViewModel,
    callsVm: CallsViewModel,
    onBack: () -> Unit,
    onOpenProfile: (Long) -> Unit,
    onOpenThread: (Long) -> Unit,
    onMessage: (String) -> Unit,
) {
    val context = LocalContext.current
    val app = context.applicationContext as CommunicationsApp
    val contacts by remember { app.contacts.observeAll() }.collectAsState(initial = emptyList())
    val chats by chatsVm.rows.collectAsStateWithLifecycle()
    val calls by callsVm.entries.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf("All") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    val foundContacts = contacts.filter { c -> matchesSearch(query, c.contact.displayName, *c.numbers.map { it.number }.toTypedArray()) }.take(20)
    val foundChats = chats.filter { r -> matchesSearch(query, r.title, r.thread.snippet, *r.thread.addresses.toTypedArray()) }.take(20)
    val foundCalls = calls.filter { e -> matchesSearch(query, e.contact?.contact?.displayName.orEmpty(), e.number) }.take(20)

    Column(Modifier.fillMaxSize()) {
        // Search field
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 12.dp, top = 12.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
            Box(
                Modifier.weight(1f).height(48.dp).border(1.dp, AppColors.Accent, RoundedCornerShape(4.dp)).background(AppColors.Card).padding(horizontal = 14.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (query.isEmpty()) Text("Search contacts, chats, calls", color = AppColors.SubText, fontSize = 15.sp)
                BasicTextField(
                    value = query, onValueChange = { query = it }, singleLine = true,
                    textStyle = TextStyle(color = AppColors.Text, fontSize = 15.sp),
                    cursorBrush = SolidColor(AppColors.Accent),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                )
            }
        }
        // Filter chips
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("All", "Contacts", "Chats", "Calls").forEach { f -> FilterChip(f, filter == f) { filter = f } }
        }
        val showContacts = filter == "All" || filter == "Contacts"
        val showChats = filter == "All" || filter == "Chats"
        val showCalls = filter == "All" || filter == "Calls"
        val nothing = (!showContacts || foundContacts.isEmpty()) && (!showChats || foundChats.isEmpty()) && (!showCalls || foundCalls.isEmpty())
        if (query.isNotBlank() && nothing) {
            Text("Nothing found for \"$query\".", color = AppColors.SubText, fontSize = 15.sp, modifier = Modifier.padding(20.dp))
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
            if (showContacts && foundContacts.isNotEmpty()) {
                item { Header("Contacts") }
                foundContacts.forEach { c -> item(key = "c${c.contact.id}") { ContactHit(c, { onOpenProfile(c.contact.id) }, onMessage) } }
            }
            if (showChats && foundChats.isNotEmpty()) {
                item { Header("Chats") }
                foundChats.forEach { r -> item(key = "t${r.thread.id}") { ChatHit(r) { onOpenThread(r.thread.id) } } }
            }
            if (showCalls && foundCalls.isNotEmpty()) {
                item { Header("Calls") }
                foundCalls.forEach { e -> item(key = "k${e.id}") { CallHit(e) { e.contact?.let { onOpenProfile(it.contact.id) } } } }
            }
        }
    }
}

@Composable
private fun FilterChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.height(36.dp).clip(RoundedCornerShape(18.dp))
            .background(if (selected) AppColors.Accent else AppColors.Card)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) { Text(label, color = if (selected) Color.White else AppColors.Text, fontSize = 14.sp, fontWeight = FontWeight.Medium) }
}

@Composable
private fun Header(title: String) {
    Text(title.uppercase(), color = AppColors.SubText, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.7.sp, modifier = Modifier.padding(top = 14.dp, bottom = 4.dp))
}

@Composable
private fun HitRow(name: String, photo: String?, title: String, sub: String, subColor: Color, onClick: () -> Unit, actions: @Composable () -> Unit = {}) {
    Column {
        Row(Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 64.dp).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Avatar(name, photo, 44.dp)
            Column(Modifier.weight(1f)) {
                Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(sub, fontSize = 13.sp, color = subColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            actions()
        }
        HorizontalDivider(color = AppColors.Line)
    }
}

@Composable
private fun ContactHit(c: ContactWithNumbers, onOpen: () -> Unit, onMessage: (String) -> Unit) {
    val context = LocalContext.current
    val number = c.mainNumber
    HitRow(c.contact.displayName, c.contact.photoPath, c.contact.displayName.ifBlank { number?.number.orEmpty() }, number?.let { "${it.label} · ${it.number}" }.orEmpty(), AppColors.SubText, onOpen) {
        if (number != null) {
            IconButton(onClick = { Phone.call(context, number.number) }) { Icon(Icons.Outlined.Phone, "Call", tint = AppColors.Incoming) }
            IconButton(onClick = { onMessage(number.number) }) { Icon(Icons.Outlined.ChatBubbleOutline, "Message", tint = AppColors.Accent) }
        }
    }
}

@Composable
private fun ChatHit(r: ThreadRow, onOpen: () -> Unit) {
    HitRow(r.title, r.contact?.contact?.photoPath, r.title, r.thread.snippet, AppColors.SubText, onOpen) {
        Text(timeLabel(r.thread.date), fontSize = 12.sp, color = AppColors.SubText)
    }
}

@Composable
private fun CallHit(e: CallEntry, onOpen: () -> Unit) {
    val context = LocalContext.current
    val name = e.contact?.contact?.displayName?.ifBlank { null } ?: e.number
    val missed = e.type == CallType.Missed
    HitRow(name, e.contact?.contact?.photoPath, name, "${e.type.label} · ${timeLabel(e.date)}", if (missed) AppColors.Outgoing else AppColors.SubText, onOpen) {
        IconButton(onClick = { Phone.call(context, e.number) }) { Icon(Icons.Outlined.Phone, "Call back", tint = if (missed) AppColors.Outgoing else AppColors.Incoming) }
    }
}
