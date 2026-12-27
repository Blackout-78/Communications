package com.blackout.communications.chats

import org.junit.Assert.assertEquals
import org.junit.Test

class AttachmentsTest {
    @Test fun bubbleNamesFilesThenText() {
        assertEquals("File: a.pdf\nFile: b.zip\nhi", bodyWithFiles(listOf("a.pdf", "b.zip"), " hi "))
        assertEquals("File: a.pdf", bodyWithFiles(listOf("a.pdf"), ""))
        assertEquals("hi", bodyWithFiles(emptyList(), "hi"))
    }

    @Test fun picturesCountAtTheirShrunkSizeAndFilesAtFullSize() {
        assertEquals(300_000L + 2_000_000L, estimatedBytes(listOf(true to 5_000_000L, false to 2_000_000L)))
        assertEquals(1_000L, estimatedBytes(listOf(true to 1_000L)))
    }

    @Test fun sizesReadPlainly() {
        assertEquals("900 B", sizeLabel(900))
        assertEquals("45 KB", sizeLabel(45_300))
        assertEquals("2.5 MB", sizeLabel(2_500_000))
    }
}
