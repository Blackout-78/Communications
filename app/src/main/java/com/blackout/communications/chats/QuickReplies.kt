package com.blackout.communications.chats

/** Short answers you can tap into the message box. Nothing is sent until you tap Send. */
object QuickReplies {
    val defaults = listOf("On my way", "See you at…", "2 minutes", "Running late", "Call me", "Got it")
    val times = listOf("4", "5", "6", "7")
    const val MAX = 9

    /** A reply ending in "…" asks for a time before it fills the box. */
    fun asksTime(reply: String) = reply.endsWith("…") || reply.endsWith("...")

    private fun stem(reply: String) = reply.removeSuffix("…").removeSuffix("...").trim()

    fun withTime(reply: String, time: String) = "${stem(reply)} $time"

    /** Trims, drops empty lines and keeps the list short enough to fit above the keyboard. */
    fun clean(replies: List<String>) = replies.map { it.trim().replace('\n', ' ') }.filter { it.isNotEmpty() }.take(MAX)

    fun encode(replies: List<String>) = clean(replies).joinToString("\n")

    /** Nothing saved yet gives the starting six; a saved empty list stays empty. */
    fun decode(saved: String?) = if (saved == null) defaults else clean(saved.split("\n"))
}
