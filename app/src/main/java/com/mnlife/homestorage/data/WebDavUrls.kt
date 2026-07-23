package com.mnlife.homestorage.data

import java.net.URI

/**
 * Helpers for building and resolving WebDAV URLs. Kept free of Android dependencies so it can be
 * unit-tested on the JVM.
 */
object WebDavUrls {

    /**
     * Resolve an href (which may be absolute, host-relative, or already a full URL) returned by a
     * server against the account's base URL, producing an absolute URL.
     */
    fun resolveHref(baseUrl: String, href: String): String {
        val trimmed = href.trim()
        if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            return trimmed
        }
        return try {
            URI(baseUrl).resolve(URI(trimmed)).toString()
        } catch (_: Exception) {
            // Fallback: naive join of origin + path.
            val origin = originOf(baseUrl)
            if (trimmed.startsWith("/")) origin + trimmed else "$baseUrl$trimmed"
        }
    }

    /** Return the scheme://host[:port] portion of a URL. */
    fun originOf(url: String): String {
        return try {
            val uri = URI(url)
            val port = if (uri.port != -1) ":${uri.port}" else ""
            "${uri.scheme}://${uri.host}$port"
        } catch (_: Exception) {
            url
        }
    }

    /**
     * Build a URL that carries basic-auth credentials in its userinfo component, i.e. the
     * `username:password` pair placed before the `@` host separator. Used to hand an authenticated
     * stream URL to an external player. The username and password are percent-encoded so that
     * special characters do not break the URL.
     */
    fun withEmbeddedCredentials(url: String, username: String, password: String): String {
        if (username.isEmpty()) return url
        val uri = URI(url)
        val userInfo = "${encodeUserInfo(username)}:${encodeUserInfo(password)}"
        val port = if (uri.port != -1) ":${uri.port}" else ""
        val path = uri.rawPath ?: ""
        val query = uri.rawQuery?.let { "?$it" } ?: ""
        return "${uri.scheme}://$userInfo@${uri.host}$port$path$query"
    }

    private fun encodeUserInfo(value: String): String {
        val sb = StringBuilder()
        for (b in value.toByteArray(Charsets.UTF_8)) {
            val c = b.toInt() and 0xFF
            val ch = c.toChar()
            if (ch.isLetterOrDigit() || ch in "-_.~") {
                sb.append(ch)
            } else {
                sb.append('%').append("%02X".format(c))
            }
        }
        return sb.toString()
    }
}
