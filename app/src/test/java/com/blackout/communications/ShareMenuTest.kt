package com.blackout.communications

import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Bug: Communications didn't show up in the share menu, so a picture from Gallery
 * (or any app) couldn't be sent into a chat. Android only lists apps whose manifest
 * accepts SEND / SEND_MULTIPLE for pictures.
 */
class ShareMenuTest {
    private val android = "http://schemas.android.com/apk/res/android"

    private fun filters(): List<Element> {
        val file = listOf(File("src/main/AndroidManifest.xml"), File("app/src/main/AndroidManifest.xml")).first { it.exists() }
        val doc = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }.newDocumentBuilder().parse(file)
        val nodes = doc.getElementsByTagName("intent-filter")
        return (0 until nodes.length).map { nodes.item(it) as Element }
    }

    private fun Element.values(tag: String, attr: String): List<String> {
        val nodes = getElementsByTagName(tag)
        return (0 until nodes.length).map { (nodes.item(it) as Element).getAttributeNS(android, attr) }
    }

    private fun acceptsPictures(action: String) = filters().any { f ->
        action in f.values("action", "name") &&
            "android.intent.category.DEFAULT" in f.values("category", "name") &&
            f.values("data", "mimeType").any { it == "image/*" }
    }

    @Test
    fun appearsInShareMenuForOnePicture() = assertTrue(acceptsPictures("android.intent.action.SEND"))

    @Test
    fun appearsInShareMenuForSeveralPictures() = assertTrue(acceptsPictures("android.intent.action.SEND_MULTIPLE"))
}
