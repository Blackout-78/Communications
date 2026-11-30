package com.blackout.communications

private val NumberPattern = Regex("""(?<!\d)\+?\(?\d[\d\s().\-]{4,}\d""")
private val DatePattern = Regex("""\d{4}-\d{2}-\d{2}""")

/** Keeps a leading + and the digits, so "(602) 555-0142" becomes "6025550142". Null if it isn't a phone number. */
fun cleanPhoneNumber(raw: String): String? {
    val trimmed = raw.trim()
    if (DatePattern.matches(trimmed)) return null
    val digits = trimmed.filter { it.isDigit() }
    if (digits.length !in 7..15) return null
    return (if (trimmed.startsWith("+")) "+" else "") + digits
}

/** First phone number found in [text], cleaned to digits, or null. */
fun findPhoneNumber(text: String): String? =
    NumberPattern.findAll(text).firstNotNullOfOrNull { cleanPhoneNumber(it.value) }
