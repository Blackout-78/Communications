package com.blackout.communications.chats

import com.blackout.communications.chats.MessageAction.Code
import com.blackout.communications.chats.MessageAction.Link
import com.blackout.communications.chats.MessageAction.Number
import org.junit.Assert.assertEquals
import org.junit.Test

class MessageActionsTest {
    private fun check(text: String, vararg expected: MessageAction) = assertEquals(text, expected.toList(), messageActions(text))

    @Test fun codes() {
        check("Your code is 339277.", Code("339277"))
        check("Your codes are 339277 584472", Code("339277"), Code("584472"))
        check("Verification code: 123-456", Code("123456"))
        check("189926 is your one-time passcode", Code("189926"))
    }

    @Test fun phoneNumbers() {
        check("Call 1-800-555-0123.", Number("1-800-555-0123"))
        check("Call (602) 555-0142 today", Number("(602) 555-0142"))
        check("Text me at 6025550142", Number("6025550142"))
        check("Ring +44 20 7946 0958", Number("+44 20 7946 0958"))
    }

    @Test fun links() {
        check("Sign in at https://www.example.com/account.", Link("https://www.example.com/account"))
        check("See www.example.com/a?id=123456 for your code", Link("www.example.com/a?id=123456"))
        check("Mail help@example.com")
    }

    @Test fun leftAlone() {
        check("See you in 2026")
        check("Code enforcement fee is $2500.00, due 12/24/2026 at 10:30")
        check("Lunch at 5?")
    }

    @Test fun popUpCopiesTheNewestReceivedCode() {
        val old = BannerLine("Your code is 339277", 1, mine = false)
        val new = BannerLine("Your code is 846185", 2, mine = false)
        assertEquals("846185", popUpCode(listOf(old, new)))
        assertEquals("846185", popUpCode(listOf(old, new, BannerLine("thanks", 3, mine = true))))
        assertEquals(null, popUpCode(listOf(old, BannerLine("See you soon", 2, mine = false))))
    }

    @Test fun mixed() = check(
        "Code 339277. Questions? 800-555-0123 or example.com",
        Code("339277"), Number("800-555-0123"), Link("example.com"),
    )

    @Test fun bankPopUpHasItsCode() {
        val text = "Mountain America: DO NOT SHARE this code. Enter 123456 online or in the mobile app. " +
            "If you did not submit this request, call 1-800-555-0123."
        assertEquals("123456", popUpCode(listOf(BannerLine(text, 0, mine = false))))
    }
}
