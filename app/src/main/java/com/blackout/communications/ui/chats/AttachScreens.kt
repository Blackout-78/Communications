package com.blackout.communications.ui.chats

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import android.util.Size
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.blackout.communications.CommunicationsApp
import com.blackout.communications.calls.Phone
import com.blackout.communications.chats.Attachment
import com.blackout.communications.chats.MAX_ATTACHMENTS
import com.blackout.communications.chats.Messenger
import com.blackout.communications.chats.estimatedBytes
import com.blackout.communications.chats.sizeLabel
import com.blackout.communications.data.mainNumber
import com.blackout.communications.data.title
import com.blackout.communications.ui.calls.ScreenHeader
import com.blackout.communications.ui.components.Avatar
import com.blackout.communications.ui.components.SquareSearchBar
import com.blackout.communications.ui.components.WordButton
import com.blackout.communications.ui.contacts.formatNumber
import com.blackout.communications.ui.theme.AppColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Where the paperclip flow is: the panel above the message bar, then one full screen at a time. */
enum class AttachStep { Closed, Panel, Files, Albums, SendTo }

/** Adds or removes one item, never going past the limit. */
private fun List<Attachment>.toggle(a: Attachment): List<Attachment> = when {
    any { it.uri == a.uri } -> filterNot { it.uri == a.uri }
    size < MAX_ATTACHMENTS -> this + a
    else -> this
}

// ---------------------------------------------------------------- Permission

private fun granted(c: Context, p: String) = c.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

private fun canSeePictures(c: Context) = when {
    Build.VERSION.SDK_INT >= 34 && granted(c, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) -> true
    Build.VERSION.SDK_INT >= 33 -> granted(c, Manifest.permission.READ_MEDIA_IMAGES)
    else -> granted(c, Manifest.permission.READ_EXTERNAL_STORAGE)
}

private fun canSeeFiles(c: Context) =
    if (Build.VERSION.SDK_INT >= 30) Environment.isExternalStorageManager() else granted(c, Manifest.permission.READ_EXTERNAL_STORAGE)

/** Returns a number that changes whenever access may have changed, so lists reload. */
@Composable
private fun accessVersion(): Int {
    var version by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) { version++; onPauseOrDispose { } }
    return version
}

@Composable
private fun AllowPictures(onDone: () -> Unit) {
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { onDone() }
    WordButton("Allow pictures", Modifier.padding(16.dp), icon = Icons.Outlined.PhotoLibrary, filled = true) {
        ask.launch(
            when {
                Build.VERSION.SDK_INT >= 34 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
                Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES)
                else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
            },
        )
    }
}

// ---------------------------------------------------------------- Reading the phone

private class Picture(val item: Attachment, val albumId: Long, val album: String)

private fun loadPictures(c: Context, limit: Int): List<Picture> = runCatching {
    val base = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
    val cols = arrayOf("_id", "_display_name", "mime_type", "_size", "bucket_id", "bucket_display_name")
    val out = ArrayList<Picture>()
    c.contentResolver.query(base, cols, null, null, "date_added DESC")?.use { q ->
        while (out.size < limit && q.moveToNext()) {
            val item = Attachment(ContentUris.withAppendedId(base, q.getLong(0)), q.getString(1) ?: "picture.jpg", q.getString(2) ?: "image/jpeg", q.getLong(3))
            out += Picture(item, q.getLong(4), q.getString(5) ?: "Pictures")
        }
    }
    out
}.getOrDefault(emptyList())

/** The newest files on the phone, any type. */
private fun loadFiles(c: Context): List<Attachment> = runCatching {
    val base = MediaStore.Files.getContentUri("external")
    val out = ArrayList<Attachment>()
    c.contentResolver.query(base, arrayOf("_id", "_display_name", "mime_type", "_size", "_data"), "_size > 0", null, "date_modified DESC")?.use { q ->
        while (out.size < 500 && q.moveToNext()) {
            val path = q.getString(4) ?: continue
            if (!File(path).isFile) continue
            out += Attachment(ContentUris.withAppendedId(base, q.getLong(0)), q.getString(1) ?: File(path).name, q.getString(2) ?: "application/octet-stream", q.getLong(3))
        }
    }
    out
}.getOrDefault(emptyList())

@Composable
private fun Thumb(uri: Uri, modifier: Modifier) {
    val context = LocalContext.current
    val bitmap by produceState<ImageBitmap?>(null, uri) {
        value = withContext(Dispatchers.IO) {
            runCatching { context.contentResolver.loadThumbnail(uri, Size(320, 320), null).asImageBitmap() }.getOrNull()
        }
    }
    val b = bitmap
    if (b != null) Image(b, "Picture", contentScale = ContentScale.Crop, modifier = modifier)
    else Box(modifier.background(AppColors.Card))
}

@Composable
private fun PictureTile(uri: Uri, selected: Boolean, modifier: Modifier, corner: Int = 12, onClick: () -> Unit) {
    val shape = RoundedCornerShape(corner.dp)
    Box(
        modifier.aspectRatio(1f).clip(shape).then(if (selected) Modifier.border(4.dp, AppColors.Accent, shape) else Modifier)
            .clickable(onClick = onClick),
    ) {
        Thumb(uri, Modifier.fillMaxSize())
        if (selected) Icon(Icons.Filled.CheckCircle, "Selected", tint = Color.White, modifier = Modifier.align(Alignment.TopEnd).padding(6.dp))
    }
}

/** A file with no picture of its own: its type and name. */
@Composable
private fun FileTile(file: Attachment, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    Box(
        Modifier.aspectRatio(1f).clip(shape).background(AppColors.Card)
            .then(if (selected) Modifier.border(4.dp, AppColors.Accent, shape) else Modifier).clickable(onClick = onClick),
    ) {
        Column(Modifier.align(Alignment.Center).padding(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(file.name.substringAfterLast('.', "file").uppercase().take(4), fontSize = 16.sp)
            Text(file.name, fontSize = 11.sp, color = AppColors.SubText, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (selected) Icon(Icons.Filled.CheckCircle, "Selected", tint = Color.White, modifier = Modifier.align(Alignment.TopEnd).padding(6.dp))
    }
}

private fun chooseLabel(count: Int, one: String) = if (count == 1) "Choose 1 $one" else "Choose $count ${one}s"

// ---------------------------------------------------------------- The panel

/** Recent pictures on top, Pick file and Pick album below. */
@Composable
fun AttachPanel(picked: List<Attachment>, onPicked: (List<Attachment>) -> Unit, onStep: (AttachStep) -> Unit) {
    val context = LocalContext.current
    BackHandler { onStep(AttachStep.Closed) }
    var asked by remember { mutableIntStateOf(0) }
    val version = accessVersion() + asked
    val allowed = remember(version) { canSeePictures(context) }
    val recent by produceState(emptyList<Attachment>(), version) {
        value = withContext(Dispatchers.IO) { if (allowed) loadPictures(context, 3).map { it.item } else emptyList() }
    }
    Column(Modifier.fillMaxWidth().background(AppColors.Background).padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Recent", color = AppColors.SubText, fontSize = 13.sp)
        if (!allowed) AllowPictures { asked++ }
        else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            repeat(3) { i ->
                val a = recent.getOrNull(i)
                if (a == null) Box(Modifier.weight(1f))
                else PictureTile(a.uri, picked.any { it.uri == a.uri }, Modifier.weight(1f)) { onPicked(picked.toggle(a)) }
            }
        }
        if (picked.isNotEmpty()) WordButton(chooseLabel(picked.size, "picture"), Modifier.fillMaxWidth(), filled = true) { onStep(AttachStep.SendTo) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Tile(Icons.Outlined.Description, "Pick file", Modifier.weight(1f)) { onPicked(emptyList()); onStep(AttachStep.Files) }
            Tile(Icons.Outlined.PhotoLibrary, "Pick album", Modifier.weight(1f)) { onPicked(emptyList()); onStep(AttachStep.Albums) }
        }
    }
}

@Composable
private fun Tile(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.heightIn(min = 84.dp).clip(RoundedCornerShape(18.dp)).background(AppColors.Card).clickable(onClick = onClick).padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
    ) {
        Icon(icon, null, tint = AppColors.Text, modifier = Modifier.size(28.dp))
        Text(label, color = AppColors.Text, fontSize = 15.sp)
    }
}

// ---------------------------------------------------------------- Full screens

/** Covers the chat, and stops touches from reaching it. */
@Composable
private fun FullScreen(content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().background(AppColors.Background).pointerInput(Unit) {}.imePadding(), content = content)
}

@Composable
fun PickFilesScreen(picked: List<Attachment>, onPicked: (List<Attachment>) -> Unit, onStep: (AttachStep) -> Unit) {
    val context = LocalContext.current
    BackHandler { onStep(AttachStep.Panel) }
    var asked by remember { mutableIntStateOf(0) }
    val version = accessVersion() + asked
    val allowed = remember(version) { canSeeFiles(context) }
    val files by produceState<List<Attachment>?>(null, version) {
        value = withContext(Dispatchers.IO) { if (allowed) loadFiles(context) else emptyList() }
    }
    val askOld = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { asked++ }
    FullScreen {
        ScreenHeader("Pick files") { onStep(AttachStep.Panel) }
        if (!allowed) {
            Text("To list your files, Android needs you to switch on file access for Communications.", color = AppColors.SubText, modifier = Modifier.padding(horizontal = 16.dp))
            WordButton("Allow files", Modifier.padding(16.dp), icon = Icons.Outlined.Description, filled = true) {
                if (Build.VERSION.SDK_INT >= 30) context.startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${context.packageName}")))
                else askOld.launch(Manifest.permission.READ_EXTERNAL_STORAGE)
            }
        } else if (files?.isEmpty() == true) Text("No files found.", color = AppColors.SubText, modifier = Modifier.padding(16.dp))
        LazyVerticalGrid(
            GridCells.Fixed(4), Modifier.weight(1f).padding(horizontal = 7.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            items(files.orEmpty(), key = { it.uri.toString() }) { f ->
                val on = picked.any { it.uri == f.uri }
                if (f.isImage || f.mime.startsWith("video/")) PictureTile(f.uri, on, Modifier, corner = 10) { onPicked(picked.toggle(f)) }
                else FileTile(f, on) { onPicked(picked.toggle(f)) }
            }
        }
        if (picked.isNotEmpty()) WordButton(chooseLabel(picked.size, "file"), Modifier.fillMaxWidth().padding(12.dp), filled = true) { onStep(AttachStep.SendTo) }
    }
}

@Composable
fun PickAlbumScreen(picked: List<Attachment>, onPicked: (List<Attachment>) -> Unit, onStep: (AttachStep) -> Unit) {
    val context = LocalContext.current
    var open by remember { mutableStateOf<Long?>(null) }
    fun back() { if (open != null) open = null else onStep(AttachStep.Panel) }
    BackHandler { back() }
    var asked by remember { mutableIntStateOf(0) }
    val version = accessVersion() + asked
    val allowed = remember(version) { canSeePictures(context) }
    val pictures by produceState(emptyList<Picture>(), version) {
        value = withContext(Dispatchers.IO) { if (allowed) loadPictures(context, 5000) else emptyList() }
    }
    val albums = remember(pictures) { pictures.groupBy { it.albumId }.values.toList() }
    val inside = pictures.filter { it.albumId == open }
    FullScreen {
        ScreenHeader(inside.firstOrNull()?.album ?: "Pick album") { back() }
        if (!allowed) AllowPictures { asked++ }
        LazyVerticalGrid(
            GridCells.Fixed(if (open == null) 2 else 4), Modifier.weight(1f).padding(horizontal = if (open == null) 12.dp else 7.dp),
            horizontalArrangement = Arrangement.spacedBy(if (open == null) 8.dp else 4.dp), verticalArrangement = Arrangement.spacedBy(if (open == null) 8.dp else 4.dp),
        ) {
            if (open == null) items(albums, key = { it.first().albumId }) { album ->
                Column(Modifier.clickable { open = album.first().albumId }) {
                    Thumb(album.first().item.uri, Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(12.dp)))
                    Text(album.first().album, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            } else items(inside, key = { it.item.uri.toString() }) { p ->
                PictureTile(p.item.uri, picked.any { it.uri == p.item.uri }, Modifier, corner = 10) { onPicked(picked.toggle(p.item)) }
            }
        }
        if (open == null) Text("Tap album to see its pictures", color = AppColors.SubText, fontSize = 13.sp, modifier = Modifier.align(Alignment.CenterHorizontally).padding(8.dp))
        if (picked.isNotEmpty()) WordButton(chooseLabel(picked.size, "picture"), Modifier.fillMaxWidth().padding(12.dp), filled = true) { onStep(AttachStep.SendTo) }
    }
}

private class Person(val name: String, val number: String, val photo: String?)

/** Who gets it. The chat you came from is already picked. */
@Composable
fun SendToScreen(
    currentName: String,
    currentNumber: String,
    currentPhoto: String?,
    picked: List<Attachment>,
    onBack: () -> Unit,
    onSend: (number: String) -> Unit,
) {
    val context = LocalContext.current
    BackHandler { onBack() }
    val app = context.applicationContext as CommunicationsApp
    val contacts by remember { app.contacts.observeAll() }.collectAsState(initial = emptyList())
    var query by remember { mutableStateOf("") }
    val current = remember(currentName, currentNumber) { Person(currentName, currentNumber, currentPhoto) }
    var chosen by remember { mutableStateOf(current) }
    val needle = query.trim().lowercase()
    val digits = query.filter { it.isDigit() }
    val others = contacts.mapNotNull { c -> c.mainNumber?.let { Person(c.title, it.number, c.contact.photoPath) } }
        .filterNot { Phone.matchKey(it.number) == Phone.matchKey(currentNumber) }
        .sortedBy { it.name.lowercase() }
    val typed = if (digits.length >= 3 && (others + current).none { Phone.matchKey(it.number) == Phone.matchKey(query) }) listOf(Person(formatNumber(query.trim()), query.trim(), null)) else emptyList()
    val shown = (typed + listOf(current) + others).filter {
        needle.isEmpty() || it.name.lowercase().contains(needle) || (digits.isNotEmpty() && it.number.filter(Char::isDigit).contains(digits))
    }
    val limit = remember { Messenger.maxMessageBytes(context) }
    val total = estimatedBytes(picked.map { it.isImage to it.size })
    FullScreen {
        ScreenHeader("Send to", onBack)
        SquareSearchBar(query, { query = it }, "Name or number", Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
        LazyColumn(Modifier.weight(1f).padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(shown) { p ->
                val on = p.number == chosen.number
                val shape = RoundedCornerShape(14.dp)
                Row(
                    Modifier.fillMaxWidth().clip(shape).background(AppColors.Card)
                        .then(if (on) Modifier.border(3.dp, AppColors.Accent, shape) else Modifier)
                        .clickable { chosen = p }.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Avatar(p.name, p.photo, 40.dp)
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(if (p === current) "${p.name} (this chat)" else p.name, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(formatNumber(p.number), fontSize = 12.sp, color = AppColors.SubText)
                    }
                    Icon(if (on) Icons.Filled.CheckCircle else Icons.Outlined.RadioButtonUnchecked, if (on) "Selected" else "Not selected", tint = AppColors.Text)
                }
            }
        }
        // What is about to be sent
        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            picked.forEach { a ->
                val tile = Modifier.size(60.dp).clip(RoundedCornerShape(10.dp))
                if (a.isImage) Thumb(a.uri, tile)
                else Box(tile.background(AppColors.Card), contentAlignment = Alignment.Center) {
                    Text(a.name.substringAfterLast('.', "file").uppercase().take(4), fontSize = 12.sp)
                }
            }
        }
        if (total > limit) Text(
            "Too big: ${sizeLabel(total)}. Your carrier's limit for one message is ${sizeLabel(limit)}.",
            color = AppColors.Missed, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 16.dp),
        )
        WordButton(
            "Send to ${chosen.name}", Modifier.fillMaxWidth().padding(12.dp), icon = Icons.AutoMirrored.Filled.Send,
            filled = total <= limit, enabled = total <= limit,
        ) { onSend(chosen.number) }
    }
}
