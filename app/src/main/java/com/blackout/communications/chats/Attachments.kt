package com.blackout.communications.chats

import android.net.Uri
import java.util.Locale

/** One thing picked to send: a picture or any other file. */
data class Attachment(val uri: Uri, val name: String, val mime: String, val size: Long) {
    val isImage get() = mime.startsWith("image/")
}

/** Most things you can send in one message. */
const val MAX_ATTACHMENTS = 5

/** Pictures are shrunk to about this size before they are sent (see Messenger). */
const val SHRUNK_PICTURE_BYTES = 300_000L

/** The words shown in a chat bubble for a message that carries files. */
fun bodyWithFiles(fileNames: List<String>, text: String): String =
    (fileNames.map { "File: $it" } + text.trim()).filter { it.isNotEmpty() }.joinToString("\n")

/** Rough size of the message once pictures are shrunk. */
fun estimatedBytes(sizes: List<Pair<Boolean, Long>>): Long =
    sizes.sumOf { (isImage, size) -> if (isImage) minOf(size, SHRUNK_PICTURE_BYTES) else size }

fun sizeLabel(bytes: Long): String = when {
    bytes >= 1_000_000 -> String.format(Locale.US, "%.1f MB", bytes / 1_000_000.0)
    bytes >= 1_000 -> "${bytes / 1_000} KB"
    else -> "$bytes B"
}
