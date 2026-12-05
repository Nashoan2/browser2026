package com.safar.browser.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress

class BrowserSecurityAndOfflineTest {

    @Test
    fun blocksPrivateAndReservedIpAddressesForSsrfProtection() {
        assertFalse(BrowserSecurityHelper.isPublicAddress(InetAddress.getByName("127.0.0.1")))
        assertFalse(BrowserSecurityHelper.isPublicAddress(InetAddress.getByName("10.0.0.1")))
        assertFalse(BrowserSecurityHelper.isPublicAddress(InetAddress.getByName("172.16.5.4")))
        assertFalse(BrowserSecurityHelper.isPublicAddress(InetAddress.getByName("192.168.1.1")))
        assertFalse(BrowserSecurityHelper.isPublicAddress(InetAddress.getByName("169.254.169.254")))
        assertFalse(BrowserSecurityHelper.isPublicAddress(InetAddress.getByName("100.64.0.1")))
        assertFalse(BrowserSecurityHelper.isPublicAddress(InetAddress.getByName("0.0.0.0")))
        assertFalse(BrowserSecurityHelper.isPublicAddress(InetAddress.getByName("fc00::1")))
        assertFalse(BrowserSecurityHelper.isPublicAddress(InetAddress.getByName("fd12:3456:789a::1")))
        assertFalse(BrowserSecurityHelper.isPublicAddress(InetAddress.getByName("::1")))

        assertTrue(BrowserSecurityHelper.isPublicAddress(InetAddress.getByName("8.8.8.8")))
        assertTrue(BrowserSecurityHelper.isPublicAddress(InetAddress.getByName("1.1.1.1")))
    }

    @Test
    fun detectsDangerousSchemesAndBlocksTrackers() {
        assertTrue(BrowserSecurityHelper.isDangerousScheme("javascript:alert(1)"))
        assertTrue(BrowserSecurityHelper.isDangerousScheme("file:///etc/passwd"))
        assertTrue(BrowserSecurityHelper.isDangerousScheme("data:text/html,<script>alert(1)</script>"))
        assertTrue(BrowserSecurityHelper.isDangerousScheme("content://com.example/secret"))
        assertFalse(BrowserSecurityHelper.isDangerousScheme("https://example.com"))
        assertFalse(BrowserSecurityHelper.isDangerousScheme("example.com"))

        assertTrue(BrowserSecurityHelper.isAdOrTrackerHost("doubleclick.net"))
        assertTrue(BrowserSecurityHelper.isAdOrTrackerHost("stats.g.doubleclick.net"))
        assertTrue(BrowserSecurityHelper.isAdOrTrackerHost("pixel.facebook.com"))
        assertFalse(BrowserSecurityHelper.isAdOrTrackerHost("en.wikipedia.org"))
    }

    @Test
    fun stripsScriptsFromOfflineHtmlAndExtractsLegacyMhtHtml() {
        val rawHtml = """
            <!DOCTYPE html>
            <html>
            <head><script>alert(1)</script></head>
            <body><h1>مرحبا</h1><script src="https://evil.test/x.js"></script></body>
            </html>
        """.trimIndent()
        val sanitized = OfflinePageManager.stripScriptsFromHtml(rawHtml)
        assertFalse(sanitized.contains("<script", ignoreCase = true))
        assertTrue(sanitized.contains("<h1>مرحبا</h1>"))

        val mht = """
            From: <Saved by WebKit>
            MIME-Version: 1.0
            Content-Type: multipart/related; boundary="----=_NextPart_000"

            ------=_NextPart_000
            Content-Type: text/html; charset="utf-8"
            Content-Transfer-Encoding: quoted-printable

            <html><body><p>Hello=20Offline</p><script>bad()</script></body></html>
            ------=_NextPart_000--
        """.trimIndent().replace("\n", "\r\n")

        val extracted = OfflinePageManager.extractHtmlFromMht(mht)
        assertNotNull(extracted)
        assertTrue(extracted!!.contains("Hello Offline"))
        assertFalse(extracted.contains("<script", ignoreCase = true))
    }

    @Test
    fun detectsHtmlErrorResponsesBeforeEmbeddingImages() {
        assertTrue(OfflinePageManager.looksLikeHtmlPayload("  <!DOCTYPE html><html>404</html>".toByteArray()))
        assertTrue(OfflinePageManager.looksLikeHtmlPayload("<html><body>Forbidden</body></html>".toByteArray()))
        assertFalse(OfflinePageManager.looksLikeHtmlPayload(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47)))
        assertFalse(OfflinePageManager.looksLikeHtmlPayload(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte())))
    }
}
