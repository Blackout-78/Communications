package com.blackout.communications.chats

/** Something in a received text that gets its own buttons. */
sealed interface MessageAction {
    val value: String
    data class Code(override val value: String) : MessageAction
    data class Number(override val value: String) : MessageAction
    data class Link(override val value: String) : MessageAction
}

private val LinkPattern = Regex(
    """(?<![\w@.])(?:https?://[^\s<>"]+|(?:www\.)?(?:[a-z0-9-]+\.)+(?:com|org|net|gov|edu|mil|io|co|us|app|info|bank|me|ly)(?![\w.-]*@)(?![\w-])(?:/[^\s<>"]*)?)""",
    RegexOption.IGNORE_CASE,
)
private val PhonePattern = Regex(
    """(?<![\w$.\-/])(?:(?:\+?1[ .\-]?)?(?:\(\d{3}\) ?|\d{3}[ .\-]?)\d{3}[ .\-]?\d{4}|\d{3}-\d{4}|\+\d(?:[ .\-]?\d){6,14})(?![\w\-/]|\.\d)""",
)
/** Numbers only count as codes when the message talks about one, so years and prices are left alone. */
private val CodeWords = Regex("""\b(?:codes?|passcodes?|pin|otp|verification|verify|one[- ]time)\b""", RegexOption.IGNORE_CASE)
private val CodePattern = Regex("""(?<![\w$.,/:#\-])(?:\d{3}[ \-]\d{3}|\d{4,20})(?![\w/:%\-]|[.,]\d)""")

/** Codes, phone numbers and links in [text], in that order, each listed once. */
fun messageActions(text: String): List<MessageAction> {
    var rest = text
    fun take(pattern: Regex, clean: (String) -> String): List<String> {
        val found = pattern.findAll(rest).toList()
        val values = found.map { clean(it.value) }.distinct()
        // Blank out what was taken, so a link's digits are not read again as a number or code.
        found.forEach { rest = rest.replaceRange(it.range, " ".repeat(it.value.length)) }
        return values
    }
    val links = take(LinkPattern) { it.trimEnd('.', ',', ';', ':', '!', '?', ')') }
    val numbers = take(PhonePattern) { it.trim() }
    val codes = if (CodeWords.containsMatchIn(rest)) take(CodePattern) { c -> c.filter { it.isDigit() } } else emptyList()
    return codes.map { MessageAction.Code(it) } + numbers.map { MessageAction.Number(it) } + links.map { MessageAction.Link(it) }
}

/** The code the pop-up's Copy button holds: the one in the newest text you received, or null. */
fun popUpCode(lines: List<BannerLine>): String? =
    lines.lastOrNull { !it.mine }?.let { messageActions(it.body).filterIsInstance<MessageAction.Code>().firstOrNull()?.value }
