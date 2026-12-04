package com.blackout.communications.chats

/**
 * BLUF Check: before a text sends, looks for a bottom line first and a clear ask.
 * Works fully offline with simple word rules. It never rewrites your words, it only reorders them.
 */
object BlufCheck {
    data class Result(val flags: List<String>, val suggestion: String) {
        val passed get() = flags.isEmpty()
    }

    const val NOT_FIRST = "Bottom line isn't first"
    const val NO_ASK = "No clear ask"

    private val ASK_START = Regex(
        "^(please|can you|could you|would you|will you|can u|pls|let me know|tell me|call|text|send|bring|grab|pick|save|meet|come|get|check|remind|wait|hold)\\b",
        RegexOption.IGNORE_CASE,
    )
    /** A time ("at 7", "6:30 pm") usually marks the bottom line. */
    private val TIME = Regex("\\b\\d{1,2}(:\\d{2})?\\s?(am|pm)?\\b", RegexOption.IGNORE_CASE)
    /** Otherwise a yes/no or a commitment ("I'll", "can't", "on my way"). */
    private val COMMIT = Regex(
        "\\b(i'?ll|i will|i'?m|i am|we'?re|we will|can'?t|won'?t|yes|no|done|on my way|omw|be there|running late|leaving|home by)\\b",
        RegexOption.IGNORE_CASE,
    )

    /** Splits a text into short parts at sentence ends and commas. */
    fun parts(text: String): List<String> =
        text.split(Regex("(?<=[.!?])\\s+|,\\s*|\\n+|\\bso\\b\\s+", RegexOption.IGNORE_CASE))
            .map { it.trim().trimEnd('.', ',') }
            .filter { it.isNotBlank() }

    fun isAsk(part: String) = part.endsWith("?") || ASK_START.containsMatchIn(part.trimStart())

    fun check(text: String): Result {
        val parts = parts(text)
        val words = text.trim().split(Regex("\\s+")).count { it.isNotBlank() }
        // Short texts ("ok", "on my way") pass right away.
        if (parts.size < 2 || words < 6) return Result(emptyList(), text.trim())

        val asks = parts.filter { isAsk(it) }
        val statements = parts - asks.toSet()
        val bottom = statements.firstOrNull { TIME.containsMatchIn(it) }
            ?: statements.firstOrNull { COMMIT.containsMatchIn(it) }
            ?: statements.firstOrNull()
        val flags = buildList {
            if (bottom != null && parts.first() != bottom) add(NOT_FIRST)
            if (asks.isEmpty()) add(NO_ASK)
        }
        val details = statements.filter { it != bottom }
        val suggestion = buildList {
            if (bottom != null) add("Bottom line: ${sentence(bottom)}")
            if (details.isNotEmpty()) add("Details: ${sentence(details.joinToString(", "))}")
            if (asks.isNotEmpty()) add("Ask: ${asks.joinToString(" ") { sentence(it, ask = true) }}")
        }.joinToString("\n")
        return Result(flags, suggestion)
    }

    private fun sentence(s: String, ask: Boolean = false): String {
        val t = s.trim().replaceFirstChar(Char::uppercase)
        return if (t.last() in ".!?") t else t + if (ask) "?" else "."
    }
}
