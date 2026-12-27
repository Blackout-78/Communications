package com.blackout.communications.ui.chats

import com.blackout.communications.ui.components.WordButton
import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.draw.drawBehind
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.blackout.communications.CommunicationsApp
import com.blackout.communications.calls.BlockedNumbers
import com.blackout.communications.calls.Phone
import com.blackout.communications.chats.Attachment
import com.blackout.communications.chats.bodyWithFiles
import com.blackout.communications.chats.ChatCache
import com.blackout.communications.chats.ChatMessage
import com.blackout.communications.chats.ChatsState
import com.blackout.communications.chats.MessageNotifications
import com.blackout.communications.chats.MessageStore
import com.blackout.communications.chats.Messenger
import com.blackout.communications.data.ContactWithNumbers
import com.blackout.communications.data.displayName
import com.blackout.communications.ui.components.Avatar
import com.blackout.communications.ui.contacts.formatNumber
import com.blackout.communications.ui.theme.AppColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ConversationScreen(
    threadId: Long,
    onBack: (() -> Unit)?,
    onOpenProfile: (Long) -> Unit,
    initialText: String = "",
    initialAttachments: List<Uri> = emptyList(),
    onDial: (String) -> Unit = {},
    onOpenChat: (String) -> Unit = {},
) {
    val context = LocalContext.current
    val app = context.applicationContext as CommunicationsApp
    val scope = rememberCoroutineScope()
    val messages by remember(threadId) { Texting.observeMessages(context, threadId) }.collectAsState(initial = ChatCache.messages[threadId] ?: emptyList())
    val flags by app.chatPrefs.state.collectAsStateWithLifecycle()

    var addresses by remember { mutableStateOf(ChatCache.threads.firstOrNull { it.id == threadId }?.addresses.orEmpty()) }
    var contact by remember { mutableStateOf<ContactWithNumbers?>(null) }
    LaunchedEffect(threadId) {
        addresses = withContext(Dispatchers.IO) { MessageStore.addresses(context, threadId) }
        contact = if (addresses.size == 1) app.contacts.findByNumber(addresses.first()) else null
    }
    val address = addresses.singleOrNull()
    val title = contact?.contact?.displayName?.ifBlank { null } ?: addresses.joinToString(", ").ifBlank { "Conversation" }

    // While this conversation is open: no notifications for it, and its messages are marked read.
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    DisposableEffect(threadId, lifecycle) {
        val watcher = androidx.lifecycle.LifecycleEventObserver { _, event ->
            when (event) {
                androidx.lifecycle.Lifecycle.Event.ON_RESUME -> ChatsState.openThread = threadId
                androidx.lifecycle.Lifecycle.Event.ON_PAUSE -> if (ChatsState.openThread == threadId) ChatsState.openThread = null
                else -> {}
            }
        }
        lifecycle.addObserver(watcher)
        onDispose {
            lifecycle.removeObserver(watcher)
            if (ChatsState.openThread == threadId) ChatsState.openThread = null
        }
    }
    val incoming = messages.count { !it.outgoing }
    LaunchedEffect(threadId, incoming) {
        withContext(Dispatchers.IO) { MessageStore.markRead(context, threadId) }
        MessageNotifications.cancelUnlessBubble(context, threadId)
    }

    var text by rememberSaveable { mutableStateOf(initialText) }
    // Messages you just sent, shown at once until the phone's storage has them.
    val pending = remember { mutableStateListOf<ChatMessage>() }
    fun saved(p: ChatMessage) = messages.any { m -> m.outgoing && m.body == p.body && m.date >= p.date - 10_000 && m.images.size == p.images.size }
    val shown = messages + pending.filterNot { saved(it) }
    LaunchedEffect(messages) { pending.removeAll { saved(it) } }
    val attachments = remember { mutableStateListOf<Uri>().apply { addAll(initialAttachments.take(5)) } }
    fun send(body: String) {
        val to = addresses.singleOrNull() ?: return
        pending += ChatMessage(
            id = -System.nanoTime(), isMms = attachments.isNotEmpty(), outgoing = true, body = body.trim(),
            date = System.currentTimeMillis(), status = ChatMessage.Status.Sending, images = attachments.toList(), from = null,
        )
        if (attachments.isNotEmpty()) Messenger.sendPictures(context, to, body.trim(), attachments.toList(), threadId)
        else Messenger.sendText(context, to, body.trim(), threadId)
        text = ""
        attachments.clear()
    }
    // Scheduled texts for this chat: they wait on the phone until their time.
    remember { com.blackout.communications.chats.ScheduledTexts.load(context.applicationContext); 0 }
    val allScheduled by com.blackout.communications.chats.ScheduledTexts.all.collectAsState()
    val scheduledHere = allScheduled.filter { it.threadId == threadId }.sortedByDescending { it.at }
    var scheduling by remember { mutableStateOf(false) }
    var openScheduled by remember { mutableStateOf<com.blackout.communications.chats.ScheduledText?>(null) }
    fun schedule(at: Long) {
        val to = addresses.singleOrNull() ?: return
        com.blackout.communications.chats.ScheduledTexts.add(context.applicationContext, threadId, to, text.trim(), at)
        text = ""
        scheduling = false
    }
    var menu by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var confirmBlock by remember { mutableStateOf(false) }
    var messageMenu by remember { mutableStateOf<ChatMessage?>(null) }
    var viewing by remember { mutableStateOf<Uri?>(null) }
    fun savePicture(uri: Uri) {
        scope.launch {
            val saved = com.blackout.communications.chats.SavePicture.save(context, uri)
            Toast.makeText(context, if (saved != null) "Saved to Pictures/Communications" else "Couldn't save this picture", Toast.LENGTH_SHORT).show()
        }
    }

    var playing by remember { mutableStateOf<Uri?>(null) }
    fun saveVideo(uri: Uri) {
        scope.launch {
            val saved = com.blackout.communications.chats.SaveVideo.save(context, uri)
            Toast.makeText(context, if (saved != null) "Saved to Movies/Communications" else "Couldn't save this video", Toast.LENGTH_SHORT).show()
        }
    }

    var attachStep by remember { mutableStateOf(AttachStep.Closed) }
    var picked by remember { mutableStateOf(emptyList<Attachment>()) }
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    fun sendPicked(to: String) {
        val here = address != null && Phone.matchKey(to) == Phone.matchKey(address)
        val images = picked.filter { it.isImage }.map { it.uri }
        val files = picked.filterNot { it.isImage }
        // Words you typed belong to this chat; they never go to someone else.
        val words = if (here) text.trim() else ""
        if (here) {
            pending += ChatMessage(
                id = -System.nanoTime(), isMms = true, outgoing = true, body = bodyWithFiles(files.map { it.name }, words),
                date = System.currentTimeMillis(), status = ChatMessage.Status.Sending, images = images, from = null,
            )
            text = ""
        }
        Messenger.sendPictures(context, to, words, images, if (here) threadId else null, files)
        picked = emptyList()
        attachStep = AttachStep.Closed
        if (!here) onOpenChat(to)
    }
    val pickWallpaper = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch { app.chatPrefs.setWallpaper(threadId, uri) }
    }

    Box(Modifier.fillMaxSize().background(AppColors.Background)) {
        // This conversation's own wallpaper, dimmed so messages stay readable.
        flags.wallpapers[threadId]?.let { path ->
            val bitmap by produceState<ImageBitmap?>(null, path, File(path).lastModified()) {
                value = withContext(Dispatchers.IO) { BitmapFactory.decodeFile(path)?.asImageBitmap() }
            }
            bitmap?.let {
                Image(it, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)))
            }
        }

        Column(Modifier.fillMaxSize().imePadding()) {
            // Header: back, picture, name, number, call, menu
            Row(Modifier.fillMaxWidth().background(AppColors.Background.copy(alpha = 0.92f)).padding(start = 4.dp, end = 4.dp, top = 12.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                if (onBack != null) WordButton("Back", Modifier.padding(start = 4.dp, end = 6.dp), icon = Icons.AutoMirrored.Filled.ArrowBack, stacked = true, onClick = onBack)
                Avatar(
                    title, contact?.contact?.photoPath, 40.dp,
                    modifier = Modifier.padding(start = if (onBack == null) 12.dp else 0.dp).clip(CircleShape)
                        .clickable(enabled = contact != null) { contact?.let { onOpenProfile(it.contact.id) } },
                )
                Column(Modifier.weight(1f).padding(start = 10.dp)) {
                    Text(title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (address != null && contact != null) Text(formatNumber(address), fontSize = 13.sp, color = AppColors.SubText)
                }
                if (address != null) WordButton("Call", Modifier.padding(end = 6.dp), icon = Icons.Outlined.Phone, stacked = true) { Phone.call(context, address) }
                Box {
                    WordButton("More", Modifier.padding(end = 4.dp), icon = Icons.Filled.MoreVert, stacked = true) { menu = true }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("Wallpaper") }, onClick = { menu = false; pickWallpaper.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) })
                        if (flags.wallpapers.containsKey(threadId)) {
                            DropdownMenuItem(text = { Text("Remove wallpaper") }, onClick = { menu = false; scope.launch { app.chatPrefs.setWallpaper(threadId, null) } })
                        }
                        DropdownMenuItem(text = { Text(if (threadId in flags.pinned) "Unpin" else "Pin to top") }, onClick = { menu = false; app.chatPrefs.togglePin(threadId) })
                        DropdownMenuItem(text = { Text(if (threadId in flags.muted) "Unmute" else "Mute") }, onClick = { menu = false; app.chatPrefs.toggleMute(threadId) })
                        if (address != null) DropdownMenuItem(text = { Text("Block") }, onClick = { menu = false; confirmBlock = true })
                        DropdownMenuItem(text = { Text("Delete conversation", color = AppColors.Missed) }, onClick = { menu = false; confirmDelete = true })
                    }
                }
            }
            HorizontalDivider(color = AppColors.Line)

            // Messages, newest at the bottom
            val items = remember(shown) { withDateBreaks(shown) }
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth(),
                reverseLayout = true,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(scheduledHere, key = { "sched-${it.id}" }) { t -> ScheduledBubble(t) { openScheduled = t } }
                items(items.reversed(), key = { it.key }) { item ->
                    when (item) {
                        is Item.Day -> Text(item.label, color = AppColors.SubText, fontSize = 12.sp, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        is Item.Msg -> MessageBubble(
                            item.m,
                            onRetry = { if (!item.m.isMms && address != null) Messenger.retrySms(context, item.m.id, address, item.m.body) },
                            onImageClick = { viewing = it },
                            onVideoClick = { playing = it },
                            onMore = { messageMenu = item.m },
                            onDial = onDial,
                            modifier = Modifier.combinedClickable(
                                onClick = {
                                    if (item.m.status == ChatMessage.Status.Failed && !item.m.isMms && address != null) {
                                        Messenger.retrySms(context, item.m.id, address, item.m.body)
                                    }
                                },
                                onLongClick = { if (item.m.body.isBlank() || item.m.images.isNotEmpty() || item.m.videos.isNotEmpty()) messageMenu = item.m },
                            ),
                        )
                    }
                }
            }

            // Pictures waiting to be sent
            if (attachments.isNotEmpty()) {
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    attachments.forEach { uri ->
                        Box {
                            UriImage(uri, Modifier.size(72.dp).clip(RoundedCornerShape(10.dp)))
                            Box(
                                Modifier.align(Alignment.TopEnd).padding(2.dp).size(22.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.7f))
                                    .clickable { attachments.remove(uri) },
                                contentAlignment = Alignment.Center,
                            ) { Icon(Icons.Filled.Close, "Remove picture", tint = Color.White, modifier = Modifier.size(14.dp)) }
                        }
                    }
                }
            }

            var quickOpen by remember { mutableStateOf(false) }
            if (attachStep == AttachStep.Panel) AttachPanel(picked, { picked = it }) { attachStep = it }
            if (addresses.size == 1) QuickReplyPanel(text = text, open = quickOpen, onClose = { quickOpen = false }, onFill = { text = it })

            // Message bar
            if (addresses.size > 1) {
                Text(
                    "Group conversations can be read here. Replying to a group isn't supported yet.",
                    color = AppColors.SubText, fontSize = 13.sp, modifier = Modifier.padding(16.dp),
                )
            } else {
                // Words under Schedule and Send; Settings > Chats can hide them.
                val labels = remember { context.getSharedPreferences("chat_look", android.content.Context.MODE_PRIVATE).getBoolean("button_labels", true) }
                Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val open = attachStep != AttachStep.Closed
                    BarButton(if (open) Icons.Filled.Close else Icons.Outlined.AttachFile, if (open) "Close attach" else "Attach", lit = open) {
                        if (open) attachStep = AttachStep.Closed
                        else {
                            keyboard?.hide(); focus.clearFocus(); quickOpen = false
                            picked = emptyList(); attachStep = AttachStep.Panel
                        }
                    }
                    Box(
                        Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(24.dp)).background(AppColors.Card).padding(horizontal = 16.dp, vertical = 12.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (text.isEmpty()) Text("Type a message", color = AppColors.SubText, fontSize = 15.sp)
                        BasicTextField(
                            value = text, onValueChange = { text = it },
                            textStyle = TextStyle(color = AppColors.Text, fontSize = 15.sp),
                            cursorBrush = SolidColor(androidx.compose.ui.graphics.Color.White),
                            maxLines = 5,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    val canSend = address != null && (text.isNotBlank() || attachments.isNotEmpty())
                    val canSchedule = address != null && text.isNotBlank() && attachments.isEmpty()
                    BarButton(Icons.Outlined.Schedule, "Schedule send", enabled = canSchedule) { scheduling = true }
                    BarButton(Icons.AutoMirrored.Filled.Send, "Send", lit = canSend, enabled = canSend) { send(text) }
                }
                // Lower row: Quick Response on the left, the labels under their buttons on the right.
                // It keeps its height, so the message bar doesn't jump when you start typing.
                Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 8.dp).heightIn(min = 48.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.weight(1f).padding(top = 4.dp)) {
                        if (addresses.size == 1 && !quickOpen) QuickReplyButton(text) { attachStep = AttachStep.Closed; quickOpen = true }
                    }
                    if (labels) listOf("Schedule", "Send").forEach { word ->
                        Text(word, color = AppColors.Text, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, softWrap = false, modifier = Modifier.width(48.dp).wrapContentWidth(unbounded = true))
                    }
                }
            }
        }
        when (attachStep) {
            AttachStep.Files -> PickFilesScreen(picked, { picked = it }) { attachStep = it }
            AttachStep.Albums -> PickAlbumScreen(picked, { picked = it }) { attachStep = it }
            AttachStep.SendTo -> address?.let {
                SendToScreen(title, it, contact?.contact?.photoPath, picked, onBack = { attachStep = AttachStep.Panel }, onSend = ::sendPicked)
            }
            else -> {}
        }
    }

    if (scheduling) ScheduleCard(onDismiss = { scheduling = false }, onPick = { schedule(it) })
    openScheduled?.let { t ->
        AlertDialog(
            onDismissRequest = { openScheduled = null },
            title = { Text("Scheduled text") },
            text = { Text("Sends ${whenLabel(t.at)}.\nThe phone must be on then.") },
            confirmButton = {
                TextButton(onClick = { com.blackout.communications.chats.ScheduledTexts.sendNow(context.applicationContext, t.id); openScheduled = null }) { Text("Send now") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        com.blackout.communications.chats.ScheduledTexts.remove(context.applicationContext, t.id)
                        text = t.body
                        openScheduled = null
                    }) { Text("Edit") }
                    TextButton(onClick = { com.blackout.communications.chats.ScheduledTexts.remove(context.applicationContext, t.id); openScheduled = null }) {
                        Text("Delete", color = AppColors.Missed)
                    }
                }
            },
        )
    }

    messageMenu?.let { m ->
        AlertDialog(
            onDismissRequest = { messageMenu = null },
            title = { Text("Message") },
            text = {
                Column {
                    if (m.body.isNotBlank()) Text("Copy text", fontSize = 16.sp, modifier = Modifier.fillMaxWidth().clickable {
                        context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("message", m.body))
                        messageMenu = null
                    }.padding(vertical = 12.dp))
                    if (m.images.isNotEmpty()) Text(if (m.images.size > 1) "Save ${m.images.size} pictures" else "Save picture", fontSize = 16.sp, modifier = Modifier.fillMaxWidth().clickable {
                        m.images.forEach { savePicture(it) }
                        messageMenu = null
                    }.padding(vertical = 12.dp))
                    if (m.videos.isNotEmpty()) Text(if (m.videos.size > 1) "Save ${m.videos.size} videos" else "Save video", fontSize = 16.sp, modifier = Modifier.fillMaxWidth().clickable {
                        m.videos.forEach { saveVideo(it) }
                        messageMenu = null
                    }.padding(vertical = 12.dp))
                    Text("Delete", fontSize = 16.sp, color = AppColors.Missed, modifier = Modifier.fillMaxWidth().clickable {
                        Messenger.scope.launch { MessageStore.deleteMessage(context, m) }
                        messageMenu = null
                    }.padding(vertical = 12.dp))
                }
            },
            confirmButton = { TextButton(onClick = { messageMenu = null }) { Text("Close") } },
        )
    }

    viewing?.let { uri ->
        androidx.compose.ui.window.Dialog(
            onDismissRequest = { viewing = null },
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Box(Modifier.fillMaxSize().background(Color.Black)) {
                UriImage(uri, Modifier.fillMaxSize(), fit = true)
                val info by produceState("", uri) {
                    value = withContext(Dispatchers.IO) {
                        runCatching {
                            val src = ImageDecoder.createSource(context.contentResolver, uri)
                            var w = 0; var h = 0
                            ImageDecoder.decodeBitmap(src) { d, i, _ -> w = i.size.width; h = i.size.height; d.setTargetSize(1, 1) }
                            val kb = (context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L) / 1024
                            "${w}x${h} px, ${kb} KB"
                        }.getOrDefault("")
                    }
                }
                if (info.isNotEmpty()) Text(info, color = Color.White, fontSize = 12.sp, modifier = Modifier.align(Alignment.BottomCenter).padding(12.dp).background(Color.Black.copy(alpha = 0.6f)).padding(horizontal = 8.dp, vertical = 4.dp))
                Row(Modifier.align(Alignment.TopStart).fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { viewing = null }) { Icon(Icons.Filled.Close, "Close", tint = Color.White) }
                    Box(Modifier.weight(1f))
                    TextButton(onClick = { savePicture(uri) }) {
                        Icon(Icons.Outlined.Download, null, tint = Color.White)
                        Text("Save", color = Color.White, modifier = Modifier.padding(start = 6.dp))
                    }
                }
            }
        }
    }

    playing?.let { uri ->
        androidx.compose.ui.window.Dialog(
            onDismissRequest = { playing = null },
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Box(Modifier.fillMaxSize().background(Color.Black)) {
                androidx.compose.ui.viewinterop.AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        android.widget.VideoView(ctx).apply {
                            val controller = android.widget.MediaController(ctx)
                            controller.setAnchorView(this)
                            setMediaController(controller)
                            setVideoURI(uri)
                            setOnPreparedListener { start() }
                            setOnErrorListener { _, _, _ ->
                                Toast.makeText(ctx, "This video can't be played", Toast.LENGTH_SHORT).show()
                                true
                            }
                        }
                    },
                    onRelease = { it.stopPlayback() },
                )
                Row(Modifier.align(Alignment.TopStart).fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { playing = null }) { Icon(Icons.Filled.Close, "Close", tint = Color.White) }
                    Box(Modifier.weight(1f))
                    TextButton(onClick = { saveVideo(uri) }) {
                        Icon(Icons.Outlined.Download, null, tint = Color.White)
                        Text("Save", color = Color.White, modifier = Modifier.padding(start = 6.dp))
                    }
                }
            }
        }
    }

    if (confirmBlock && address != null) {
        com.blackout.communications.ui.components.BlockConfirmDialog(
            who = title,
            isContact = contact != null,
            onConfirm = {
                confirmBlock = false
                val ok = BlockedNumbers.block(context, address, "chat menu")
                Toast.makeText(context, if (ok) "Blocked. Their calls and texts will be stopped." else "Couldn't block this number", Toast.LENGTH_SHORT).show()
            },
            onDismiss = { confirmBlock = false },
        )
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete this conversation?") },
            text = { Text("This deletes every message in it from this phone.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    Messenger.scope.launch { MessageStore.deleteThread(context, threadId); app.chatPrefs.forget(threadId) }
                    onBack?.invoke()
                }) { Text("Delete", color = AppColors.Missed) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
}

private sealed interface Item {
    val key: String
    data class Day(val label: String) : Item { override val key get() = "d-$label" }
    data class Msg(val m: ChatMessage) : Item { override val key get() = (if (m.isMms) "mms-" else "sms-") + m.id }
}

private fun withDateBreaks(messages: List<ChatMessage>): List<Item> {
    val out = ArrayList<Item>()
    var lastDay = ""
    messages.forEach { m ->
        val day = dayLabel(m.date)
        if (day != lastDay) { out += Item.Day(day); lastDay = day }
        out += Item.Msg(m)
    }
    return out
}

private fun dayLabel(time: Long): String {
    val c = Calendar.getInstance().apply { timeInMillis = time }
    val now = Calendar.getInstance()
    if (c.get(Calendar.YEAR) == now.get(Calendar.YEAR) && c.get(Calendar.DAY_OF_YEAR) == now.get(Calendar.DAY_OF_YEAR)) return "Today"
    now.add(Calendar.DAY_OF_YEAR, -1)
    if (c.get(Calendar.YEAR) == now.get(Calendar.YEAR) && c.get(Calendar.DAY_OF_YEAR) == now.get(Calendar.DAY_OF_YEAR)) return "Yesterday"
    return SimpleDateFormat("EEE, MMM d, yyyy", Locale.getDefault()).format(Date(time))
}

@Composable
private fun MessageBubble(m: ChatMessage, onRetry: () -> Unit, onImageClick: (Uri) -> Unit, onVideoClick: (Uri) -> Unit, onMore: () -> Unit, onDial: (String) -> Unit, modifier: Modifier) {
    val mine = m.outgoing
    val hasMedia = m.images.isNotEmpty() || m.videos.isNotEmpty()
    val failed = m.status == ChatMessage.Status.Failed
    val shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = if (mine) 18.dp else 4.dp, bottomEnd = if (mine) 4.dp else 18.dp)
    val time = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(m.date))
    Column(Modifier.fillMaxWidth(), horizontalAlignment = if (mine) Alignment.End else Alignment.Start, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Column(
            modifier
                .widthIn(max = 290.dp)
                .clip(shape)
                .background(if (mine) AppColors.MyBubble else AppColors.TheirBubble)
                .then(if (failed) Modifier.border(2.dp, AppColors.Outgoing, shape) else Modifier)
                .padding(horizontal = if (hasMedia) 6.dp else 14.dp, vertical = if (hasMedia) 6.dp else 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            m.images.forEach { uri ->
                UriImage(uri, Modifier.widthIn(max = 260.dp).heightIn(max = 320.dp).clip(RoundedCornerShape(12.dp)).clickable { onImageClick(uri) })
            }
            m.videos.forEach { uri ->
                VideoThumb(uri, Modifier.widthIn(max = 260.dp).heightIn(max = 320.dp).clip(RoundedCornerShape(12.dp)).clickable { onVideoClick(uri) })
            }
            if (m.body.isNotBlank()) {
                val textColor = AppColors.onColor(if (mine) AppColors.MyBubble else AppColors.TheirBubble)
                SelectableBody(m.body, linkify(m.body, textColor), textColor, Modifier.padding(horizontal = if (hasMedia) 8.dp else 0.dp), onMore)
            }
            if (!mine) Text(
                time,
                fontSize = 11.sp,
                color = AppColors.onColor(AppColors.TheirBubble).copy(alpha = 0.75f),
                modifier = Modifier.align(Alignment.End).padding(horizontal = if (hasMedia) 8.dp else 0.dp),
            )
        }
        if (!mine) MessageActionButtons(m.body, onDial)
        // Plain status word under your own texts: Sending, Sent, Delivered, Failed.
        if (mine) {
            val label = statusLabel(m.status, time)
            val color = when (m.status) {
                ChatMessage.Status.Delivered -> AppColors.Incoming
                ChatMessage.Status.Failed -> AppColors.Outgoing
                else -> AppColors.SubText
            }
            Text(
                label,
                fontSize = 12.sp,
                fontWeight = if (failed || m.status == ChatMessage.Status.Delivered) FontWeight.SemiBold else FontWeight.Normal,
                color = color,
                modifier = if (failed) Modifier.clickable(onClickLabel = "Retry", onClick = onRetry).padding(vertical = 6.dp, horizontal = 4.dp) else Modifier.padding(horizontal = 4.dp),
            )
        }
    }
}

private fun whenLabel(at: Long): String = SimpleDateFormat("EEE, MMM d · h:mm a", Locale.getDefault()).format(Date(at))

/** A text waiting to go out: dashed outline, with its time underneath. */
@Composable
private fun ScheduledBubble(t: com.blackout.communications.chats.ScheduledText, onClick: () -> Unit) {
    val shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = 18.dp, bottomEnd = 4.dp)
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Box(
            Modifier.widthIn(max = 290.dp).clip(shape).clickable(onClickLabel = "Change scheduled text", onClick = onClick)
                .drawBehind {
                    val w = 2.dp.toPx()
                    drawRoundRect(
                        AppColors.Accent, topLeft = androidx.compose.ui.geometry.Offset(w / 2, w / 2),
                        size = androidx.compose.ui.geometry.Size(size.width - w, size.height - w),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(16.dp.toPx()),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(w, pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(10f, 8f))),
                    )
                }
                .padding(horizontal = 14.dp, vertical = 10.dp),
        ) { Text(t.body, color = AppColors.Text, fontSize = 15.sp) }
        Row(Modifier.clickable(onClick = onClick).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Icon(Icons.Outlined.Schedule, null, tint = AppColors.Accent, modifier = Modifier.size(14.dp))
            Text("Scheduled · ${whenLabel(t.at)} · Edit", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = AppColors.Accent)
        }
    }
}

/** Schedule send card: quick times, or any date and time. */
@Composable
private fun ScheduleCard(onDismiss: () -> Unit, onPick: (Long) -> Unit) {
    val context = LocalContext.current
    val options = remember { com.blackout.communications.chats.quickTimes(Calendar.getInstance()) }
    fun pickAny() {
        val now = Calendar.getInstance()
        android.app.DatePickerDialog(context, { _, y, m, d ->
            android.app.TimePickerDialog(context, { _, h, min ->
                val at = Calendar.getInstance().apply { set(y, m, d, h, min, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
                if (at > System.currentTimeMillis()) onPick(at)
                else android.widget.Toast.makeText(context, "Pick a time in the future", android.widget.Toast.LENGTH_SHORT).show()
            }, now.get(Calendar.HOUR_OF_DAY), now.get(Calendar.MINUTE), android.text.format.DateFormat.is24HourFormat(context)).show()
        }, now.get(Calendar.YEAR), now.get(Calendar.MONTH), now.get(Calendar.DAY_OF_MONTH)).apply { datePicker.minDate = now.timeInMillis - 1000 }.show()
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Outlined.Schedule, null, tint = AppColors.Accent) },
        title = { Text("Schedule send") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                options.forEach { (label, at) ->
                    Box(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(10.dp)).background(AppColors.Card)
                            .clickable { onPick(at) }.padding(horizontal = 14.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) { Text(label, fontSize = 15.sp) }
                }
                Box(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(10.dp)).clickable { pickAny() }.padding(horizontal = 14.dp),
                    contentAlignment = Alignment.CenterStart,
                ) { Text("Pick date & time", fontSize = 15.sp, color = AppColors.Accent, fontWeight = FontWeight.SemiBold) }
                Text("Sends from this phone at that time. The phone must be on.", fontSize = 12.sp, color = AppColors.SubText)
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** The words shown under a text you sent. */
internal fun statusLabel(status: ChatMessage.Status, time: String): String = when (status) {
    ChatMessage.Status.Received -> time
    ChatMessage.Status.Sending -> "Sending…"
    ChatMessage.Status.Sent -> "Sent · $time"
    ChatMessage.Status.Delivered -> "Delivered · $time"
    ChatMessage.Status.Failed -> "Failed — tap to retry"
}

/** Message text you can highlight. A bar over the highlight offers Copy, Call (if the message has a number) and More. */
@Composable
private fun SelectableBody(body: String, text: androidx.compose.ui.text.AnnotatedString, color: Color, modifier: Modifier, onMore: () -> Unit) {
    val context = LocalContext.current
    val density = androidx.compose.ui.platform.LocalDensity.current
    var barRect by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    var copySelection by remember { mutableStateOf<(() -> Unit)?>(null) }
    val toolbar = remember {
        object : androidx.compose.ui.platform.TextToolbar {
            override val status: androidx.compose.ui.platform.TextToolbarStatus
                get() = if (barRect != null) androidx.compose.ui.platform.TextToolbarStatus.Shown else androidx.compose.ui.platform.TextToolbarStatus.Hidden

            override fun showMenu(
                rect: androidx.compose.ui.geometry.Rect,
                onCopyRequested: (() -> Unit)?,
                onPasteRequested: (() -> Unit)?,
                onCutRequested: (() -> Unit)?,
                onSelectAllRequested: (() -> Unit)?,
            ) {
                barRect = rect
                copySelection = onCopyRequested
            }

            override fun hide() {
                barRect = null
                copySelection = null
            }
        }
    }
    val hasNumber = remember(body) { com.blackout.communications.findPhoneNumber(body) != null }
    Box(modifier) {
        val bright = Color(0xFF4DA3FF)
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.ui.platform.LocalTextToolbar provides toolbar,
            androidx.compose.foundation.text.selection.LocalTextSelectionColors provides
                androidx.compose.foundation.text.selection.TextSelectionColors(handleColor = bright, backgroundColor = bright.copy(alpha = 0.55f)),
        ) {
            androidx.compose.foundation.text.selection.SelectionContainer {
                Text(text, color = color, fontSize = 15.sp, lineHeight = 21.sp)
            }
        }
        barRect?.let { r ->
            androidx.compose.ui.window.Popup(
                alignment = Alignment.TopStart,
                offset = androidx.compose.ui.unit.IntOffset(r.left.toInt(), r.top.toInt() - with(density) { 48.dp.roundToPx() }),
            ) {
                Row(
                    Modifier.clip(RoundedCornerShape(12.dp)).background(AppColors.Card).padding(horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Copy", color = AppColors.Text, fontSize = 14.sp, modifier = Modifier.clickable {
                        copySelection?.invoke()
                        barRect = null
                    }.padding(horizontal = 10.dp, vertical = 12.dp))
                    if (hasNumber) Text("Call", color = Color(0xFF4ADE80), fontSize = 14.sp, modifier = Modifier.clickable {
                        copySelection?.invoke()
                        barRect = null
                        val clip = context.getSystemService(ClipboardManager::class.java).primaryClip
                        val selected = clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                        val phone = com.blackout.communications.findPhoneNumber(selected)
                        if (phone != null) com.blackout.communications.calls.Phone.call(context, phone)
                        else Toast.makeText(context, "Highlight a phone number to call", Toast.LENGTH_SHORT).show()
                    }.padding(horizontal = 10.dp, vertical = 12.dp))
                    Text("More", color = AppColors.SubText, fontSize = 14.sp, modifier = Modifier.clickable {
                        barRect = null
                        onMore()
                    }.padding(horizontal = 10.dp, vertical = 12.dp))
                }
            }
        }
    }
}

/** A video's first frame with a play button on top. Tap to play. */
@Composable
private fun VideoThumb(uri: Uri, modifier: Modifier) {
    val context = LocalContext.current
    val frame by produceState<ImageBitmap?>(null, uri) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val r = android.media.MediaMetadataRetriever()
                try {
                    r.setDataSource(context, uri)
                    r.getFrameAtTime(0, android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC)?.asImageBitmap()
                } finally {
                    r.release()
                }
            }.getOrNull()
        }
    }
    Box(modifier, contentAlignment = Alignment.Center) {
        val f = frame
        if (f != null) Image(f, "Video", contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
        else Box(Modifier.size(160.dp).background(Color(0xFF2E2E33)))
        Box(Modifier.size(52.dp).clip(androidx.compose.foundation.shape.CircleShape).background(Color.Black.copy(alpha = 0.55f)), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.PlayArrow, "Play video", tint = Color.White, modifier = Modifier.size(32.dp))
        }
    }
}

/** Shows a picture from a content address, shrunk to screen size. */
@Composable
fun UriImage(uri: Uri, modifier: Modifier, fit: Boolean = false) {
    val context = LocalContext.current
    val bitmap by produceState<ImageBitmap?>(null, uri) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { d, info, _ ->
                    val s = minOf(1f, (if (fit) 4096f else 900f) / maxOf(info.size.width, info.size.height))
                    d.setTargetSize((info.size.width * s).toInt().coerceAtLeast(1), (info.size.height * s).toInt().coerceAtLeast(1))
                }.asImageBitmap()
            }.getOrNull()
        }
    }
    val b = bitmap
    if (b != null) Image(b, "Picture", contentScale = if (fit) ContentScale.Fit else ContentScale.Crop, filterQuality = if (fit) androidx.compose.ui.graphics.FilterQuality.High else androidx.compose.ui.graphics.FilterQuality.Low, modifier = modifier)
    else Box(modifier.size(160.dp).background(Color(0xFF2E2E33)))
}

/**
 * Turns web addresses in a message into real links. Tapping one opens your default web browser.
 * (The browser goes online, not Communications.)
 */
private fun linkify(text: String, color: Color): androidx.compose.ui.text.AnnotatedString {
    val matcher = android.util.Patterns.WEB_URL.matcher(text)
    return androidx.compose.ui.text.buildAnnotatedString {
        var last = 0
        while (matcher.find()) {
            val start = matcher.start()
            val end = matcher.end()
            val raw = text.substring(start, end)
            // Skip things like "3.5" or "e.g" that only look like addresses.
            if (!raw.contains('.') || raw.first().isDigit() && !raw.contains('/')) continue
            append(text.substring(last, start))
            val url = if (raw.startsWith("http://", true) || raw.startsWith("https://", true)) raw else "https://$raw"
            withLink(
                androidx.compose.ui.text.LinkAnnotation.Url(
                    url,
                    androidx.compose.ui.text.TextLinkStyles(
                        androidx.compose.ui.text.SpanStyle(color = color, textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline),
                    ),
                ),
            ) { append(raw) }
            last = end
        }
        append(text.substring(last))
    }
}

/** One round button on the message bar. It lights up navy while pressed; Send also stays lit while there is something to send. */
@Composable
private fun BarButton(icon: ImageVector, label: String, lit: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val on = lit || pressed
    Box(
        Modifier.size(48.dp).clip(CircleShape).background(if (on) AppColors.Accent else AppColors.Card)
            .clickable(interactionSource = source, indication = LocalIndication.current, enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, label, tint = if (on) AppColors.onColor(AppColors.Accent) else AppColors.Text, modifier = Modifier.size(24.dp)) }
}
