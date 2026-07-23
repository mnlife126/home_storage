package com.mnlife.homestorage.data

import java.util.UUID

/**
 * A configured WebDAV connection. Passwords are stored separately in an encrypted store
 * (see [AccountStore]); this model only carries the non-secret metadata plus, transiently,
 * the password when editing.
 */
data class Account(
    val id: String = UUID.randomUUID().toString(),
    val label: String,
    val baseUrl: String,
    val username: String,
    val password: String = "",
) {
    /** The base URL guaranteed to end with a single trailing slash. */
    val normalizedBaseUrl: String
        get() = if (baseUrl.endsWith("/")) baseUrl else "$baseUrl/"
}
