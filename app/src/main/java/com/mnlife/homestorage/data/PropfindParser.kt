package com.mnlife.homestorage.data

import org.xml.sax.InputSource
import java.io.StringReader
import java.net.URLDecoder
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.parsers.ParserConfigurationException
import org.w3c.dom.Element
import org.w3c.dom.Node

/**
 * Minimal, dependency-free parser for WebDAV `PROPFIND` multistatus (207) responses.
 *
 * The parser is deliberately namespace-agnostic (it matches on local element names) so that it
 * works across servers that use different prefixes for the `DAV:` namespace.
 */
object PropfindParser {

    private val httpDateFormats: List<SimpleDateFormat> = listOf(
        // RFC 1123 (the standard for getlastmodified)
        "EEE, dd MMM yyyy HH:mm:ss zzz",
        // RFC 1036
        "EEEE, dd-MMM-yy HH:mm:ss zzz",
        // ISO-8601 (some servers)
        "yyyy-MM-dd'T'HH:mm:ss'Z'",
    ).map { pattern ->
        SimpleDateFormat(pattern, Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
    }

    /**
     * Parse a multistatus response body.
     *
     * @param xml The raw XML body of the PROPFIND response.
     * @param requestPath The decoded path that was requested (used to filter out the collection
     *   itself so callers only receive its children). May be null to keep every entry.
     * @return The list of entries, with the requested collection itself removed when [requestPath]
     *   is provided.
     */
    fun parse(xml: String, requestPath: String? = null): List<StorageFile> {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            // Harden against XXE — this XML comes from a remote server.
            //
            // Not every parser recognizes every feature. In particular, Android's
            // bundled (Expat-based) parser does not support the Apache-specific
            // "disallow-doctype-decl" feature and throws ParserConfigurationException
            // whose message is the feature URI. Setting each feature defensively lets
            // unsupported ones degrade gracefully instead of surfacing a cryptic
            // "http://apache.org/xml/features/disallow-doctype-decl" error to the user.
            trySetFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
            trySetFeature("http://xml.org/sax/features/external-general-entities", false)
            trySetFeature("http://xml.org/sax/features/external-parameter-entities", false)
            trySetFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false)
            isExpandEntityReferences = false
        }
        val doc = try {
            factory.newDocumentBuilder().parse(InputSource(StringReader(xml)))
        } catch (e: org.xml.sax.SAXException) {
            throw notWebDavResponse(e)
        } catch (e: java.io.IOException) {
            throw notWebDavResponse(e)
        }

        val normalizedRequest = requestPath?.let { normalizePath(it) }
        val result = mutableListOf<StorageFile>()

        val responses = doc.getElementsByTagNameNS("*", "response")
        for (i in 0 until responses.length) {
            val response = responses.item(i) as? Element ?: continue
            val file = parseResponse(response) ?: continue
            if (normalizedRequest != null && normalizePath(pathOf(file.path)) == normalizedRequest) {
                // Skip the collection itself.
                continue
            }
            result.add(file)
        }
        return result
    }

    /**
     * Set a parser feature, ignoring it if the underlying parser does not recognize or support it.
     *
     * Different XML parser implementations (JVM's Xerces vs. Android's Expat) support different
     * feature sets. Attempting to set an unsupported feature throws [ParserConfigurationException],
     * so we swallow that here to keep the parser usable across platforms.
     */
    private fun DocumentBuilderFactory.trySetFeature(name: String, value: Boolean) {
        try {
            setFeature(name, value)
        } catch (_: ParserConfigurationException) {
            // Feature not recognized/supported by this parser — safe to ignore.
        }
    }

    /**
     * Build a clear, actionable error for the common case where the response body is not valid
     * WebDAV XML — for example an HTML page returned by a NAS web UI instead of a WebDAV endpoint,
     * which otherwise fails with a cryptic parser message like
     * "http://apache.org/xml/features/disallow-doctype-decl".
     */
    private fun notWebDavResponse(cause: Throwable): WebDavResponseException =
        WebDavResponseException(
            "The server did not return a valid WebDAV response. Make sure the URL points to a " +
                "WebDAV endpoint (not a web login page).",
            cause,
        )

    private fun parseResponse(response: Element): StorageFile? {
        val href = firstChildText(response, "href")?.trim() ?: return null

        var isDirectory = false
        var size: Long? = null
        var lastModified: Long? = null
        var contentType: String? = null
        var displayName: String? = null

        val propstats = childElementsNS(response, "propstat")
        for (propstat in propstats) {
            // Only trust props from a 2xx propstat.
            val status = firstChildText(propstat, "status")
            if (status != null && !status.contains(" 200 ")) continue
            val prop = childElementsNS(propstat, "prop").firstOrNull() ?: continue

            childElementsNS(prop, "resourcetype").firstOrNull()?.let { rt ->
                if (childElementsNS(rt, "collection").isNotEmpty()) isDirectory = true
            }
            firstChildText(prop, "getcontentlength")?.trim()?.toLongOrNull()?.let { size = it }
            firstChildText(prop, "getlastmodified")?.let { lastModified = parseHttpDate(it) }
            firstChildText(prop, "getcontenttype")?.trim()?.takeIf { it.isNotEmpty() }
                ?.let { contentType = it }
            firstChildText(prop, "displayname")?.trim()?.takeIf { it.isNotEmpty() }
                ?.let { displayName = it }
        }

        val name = displayName ?: nameFromHref(href)
        return StorageFile(
            path = href,
            name = name,
            isDirectory = isDirectory,
            size = if (isDirectory) null else size,
            lastModifiedEpochMillis = lastModified,
            contentType = contentType,
        )
    }

    /** Extract the last path segment of an href and URL-decode it. */
    fun nameFromHref(href: String): String {
        val path = pathOf(href).trimEnd('/')
        val segment = path.substringAfterLast('/')
        return decode(segment)
    }

    /** Return just the path component of an href (strips scheme/host and query). */
    private fun pathOf(href: String): String {
        val noQuery = href.substringBefore('?')
        // Strip scheme://host if present.
        val schemeIdx = noQuery.indexOf("://")
        return if (schemeIdx >= 0) {
            val afterScheme = noQuery.substring(schemeIdx + 3)
            val slash = afterScheme.indexOf('/')
            if (slash >= 0) afterScheme.substring(slash) else "/"
        } else {
            noQuery
        }
    }

    private fun normalizePath(path: String): String {
        val decoded = decode(path)
        val trimmed = decoded.trim().trimEnd('/')
        return if (trimmed.isEmpty()) "/" else trimmed
    }

    private fun decode(s: String): String = try {
        URLDecoder.decode(s, "UTF-8")
    } catch (_: Exception) {
        s
    }

    private fun parseHttpDate(raw: String): Long? {
        val value = raw.trim()
        for (format in httpDateFormats) {
            try {
                return format.parse(value)?.time
            } catch (_: Exception) {
                // try next format
            }
        }
        return null
    }

    private fun firstChildText(parent: Element, localName: String): String? {
        val el = childElementsNS(parent, localName).firstOrNull() ?: return null
        return el.textContent
    }

    private fun childElementsNS(parent: Element, localName: String): List<Element> {
        val out = mutableListOf<Element>()
        val children = parent.childNodes
        for (i in 0 until children.length) {
            val node = children.item(i)
            if (node.nodeType == Node.ELEMENT_NODE) {
                val el = node as Element
                if (el.localName == localName || el.nodeName.substringAfter(':') == localName) {
                    out.add(el)
                }
            }
        }
        return out
    }
}
