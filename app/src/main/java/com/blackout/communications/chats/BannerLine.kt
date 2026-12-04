package com.blackout.communications.chats

/** One text in the pop-down banner. [mine] is true for texts you sent. */
data class BannerLine(val body: String, val date: Long, val mine: Boolean) {
    companion object {
        /** How many texts the banner shows when you pull its handle down. */
        const val SHOWN = 3

        /** The newest [count] texts, oldest first, so they read top to bottom like the chat. */
        fun newest(lines: List<BannerLine>, count: Int = SHOWN): List<BannerLine> =
            lines.sortedBy { it.date }.takeLast(count)
    }
}
