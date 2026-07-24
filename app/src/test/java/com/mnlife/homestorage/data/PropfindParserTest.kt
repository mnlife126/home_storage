package com.mnlife.homestorage.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PropfindParserTest {

    private val sample = """
        <?xml version="1.0" encoding="utf-8"?>
        <D:multistatus xmlns:D="DAV:">
          <D:response>
            <D:href>/dav/</D:href>
            <D:propstat>
              <D:prop>
                <D:resourcetype><D:collection/></D:resourcetype>
                <D:getlastmodified>Mon, 12 Jan 2026 10:00:00 GMT</D:getlastmodified>
              </D:prop>
              <D:status>HTTP/1.1 200 OK</D:status>
            </D:propstat>
          </D:response>
          <D:response>
            <D:href>/dav/Movies/</D:href>
            <D:propstat>
              <D:prop>
                <D:resourcetype><D:collection/></D:resourcetype>
                <D:displayname>Movies</D:displayname>
              </D:prop>
              <D:status>HTTP/1.1 200 OK</D:status>
            </D:propstat>
          </D:response>
          <D:response>
            <D:href>/dav/holiday%20clip.mp4</D:href>
            <D:propstat>
              <D:prop>
                <D:resourcetype/>
                <D:getcontentlength>1048576</D:getcontentlength>
                <D:getcontenttype>video/mp4</D:getcontenttype>
                <D:getlastmodified>Tue, 13 Jan 2026 08:30:00 GMT</D:getlastmodified>
              </D:prop>
              <D:status>HTTP/1.1 200 OK</D:status>
            </D:propstat>
          </D:response>
        </D:multistatus>
    """.trimIndent()

    @Test
    fun parsesChildrenAndExcludesSelf() {
        val files = PropfindParser.parse(sample, requestPath = "/dav/")
        assertEquals(2, files.size)
    }

    @Test
    fun parsesDirectoryEntry() {
        val files = PropfindParser.parse(sample, requestPath = "/dav/")
        val movies = files.first { it.name == "Movies" }
        assertTrue(movies.isDirectory)
        assertNull(movies.size)
    }

    @Test
    fun parsesFileMetadata() {
        val files = PropfindParser.parse(sample, requestPath = "/dav/")
        val clip = files.first { it.name == "holiday clip.mp4" }
        assertFalse(clip.isDirectory)
        assertEquals(1048576L, clip.size)
        assertEquals("video/mp4", clip.contentType)
        assertNotNull(clip.lastModifiedEpochMillis)
    }

    @Test
    fun decodesPercentEncodedNames() {
        assertEquals("holiday clip.mp4", PropfindParser.nameFromHref("/dav/holiday%20clip.mp4"))
        assertEquals("folder", PropfindParser.nameFromHref("https://h/dav/folder/"))
    }

    @Test
    fun ignoresNon200Propstat() {
        val xml = """
            <D:multistatus xmlns:D="DAV:">
              <D:response>
                <D:href>/dav/file.txt</D:href>
                <D:propstat>
                  <D:prop><D:getcontentlength>10</D:getcontentlength></D:prop>
                  <D:status>HTTP/1.1 200 OK</D:status>
                </D:propstat>
                <D:propstat>
                  <D:prop><D:getcontenttype/></D:prop>
                  <D:status>HTTP/1.1 404 Not Found</D:status>
                </D:propstat>
              </D:response>
            </D:multistatus>
        """.trimIndent()
        val files = PropfindParser.parse(xml, requestPath = "/other/")
        assertEquals(1, files.size)
        assertEquals(10L, files[0].size)
        assertNull(files[0].contentType)
    }

    @Test
    fun throwsClearErrorForHtmlBody() {
        val html = """
            <!DOCTYPE html>
            <html><head><title>Login</title></head>
            <body>Please sign in</body></html>
        """.trimIndent()
        val error = assertThrows(WebDavResponseException::class.java) {
            PropfindParser.parse(html, requestPath = "/")
        }
        assertTrue(error.message?.contains("WebDAV") == true)
    }
}
