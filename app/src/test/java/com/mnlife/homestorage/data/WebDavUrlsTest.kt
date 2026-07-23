package com.mnlife.homestorage.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WebDavUrlsTest {

    @Test
    fun resolvesHostRelativeHref() {
        val resolved = WebDavUrls.resolveHref("https://example.com/dav/", "/dav/Movies/")
        assertEquals("https://example.com/dav/Movies/", resolved)
    }

    @Test
    fun keepsAbsoluteHref() {
        val href = "https://cdn.example.com/x.mp4"
        assertEquals(href, WebDavUrls.resolveHref("https://example.com/dav/", href))
    }

    @Test
    fun originStripsPath() {
        assertEquals("https://example.com", WebDavUrls.originOf("https://example.com/dav/x"))
        assertEquals("http://host:8080", WebDavUrls.originOf("http://host:8080/a/b"))
    }

    @Test
    fun embedsCredentialsWithEncoding() {
        val url = WebDavUrls.withEmbeddedCredentials(
            url = "https://example.com/dav/clip.mp4",
            username = "user@home",
            password = "p@ss word",
        )
        // Username/password special characters must be percent-encoded in the userinfo.
        assertTrue(url.contains("user%40home"))
        assertTrue(url.contains("p%40ss%20word"))
        assertTrue(url.contains("@example.com/dav/clip.mp4"))
    }

    @Test
    fun embedCredentialsNoopWhenNoUser() {
        val url = "https://example.com/dav/clip.mp4"
        assertEquals(url, WebDavUrls.withEmbeddedCredentials(url, "", ""))
    }

    @Test
    fun embedsCredentialsPreservingPort() {
        val url = WebDavUrls.withEmbeddedCredentials(
            url = "http://host:8080/dav/a.mp4",
            username = "u",
            password = "p",
        )
        val expected = "http://" + "u:p@" + "host:8080/dav/a.mp4"
        assertEquals(expected, url)
    }
}
