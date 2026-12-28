package com.github.libretube.util

import java.net.URI
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

enum class AccountInputError { SERVER, USER, PASSWORD_SHORT }

const val MIN_PASSWORD_LENGTH = 8

/** Client-side check of the "connect account" sheet; null means the input can be sent. */
fun validateAccountInput(
    server: String,
    user: String,
    password: String,
    registering: Boolean
): AccountInputError? {
    if (!isHttpUrl(server.trim())) return AccountInputError.SERVER
    if (user.isBlank()) return AccountInputError.USER
    // count characters (code points), not bytes
    if (registering && password.codePointCount(0, password.length) < MIN_PASSWORD_LENGTH) {
        return AccountInputError.PASSWORD_SHORT
    }
    return null
}

private fun isHttpUrl(text: String): Boolean {
    val uri = runCatching { URI(text) }.getOrNull() ?: return false
    return (uri.scheme.equals("http", true) || uri.scheme.equals("https", true)) &&
        !uri.host.isNullOrEmpty()
}

/**
 * Parses a user-entered server address. Same rules as the sync server setting: http(s) only,
 * no query, fragment or credentials. Returns null when it can't be used.
 */
fun parseServerUrl(text: String): HttpUrl? {
    val url = text.trim().toHttpUrlOrNull() ?: return null
    if (url.query != null || url.fragment != null ||
        url.username.isNotEmpty() || url.password.isNotEmpty()) return null
    return url
}

/** The GenTube sync server address as stored: exactly one trailing slash. */
fun HttpUrl.toSyncServerValue(): String = toString().trimEnd('/') + "/"

/**
 * Value to store for a sync server the user just connected to. The same server as [current] keeps
 * [current] unchanged: the owner of the kept sync queue is a hash of the stored address, so signing
 * in again must not turn "https://h" into "https://h/".
 */
fun syncServerValueToStore(typed: HttpUrl, current: String): String {
    val value = typed.toSyncServerValue()
    return if (parseServerUrl(current)?.toSyncServerValue() == value) current else value
}

/** Known account errors of the GenTube sync server (its English messages are never shown). */
enum class ServerAccountError {
    WRONG_CREDENTIALS, NAME_TAKEN, PASSWORD_TOO_SHORT, PASSWORD_BREACHED, REGISTRATION_DISABLED, UNKNOWN
}

/**
 * Maps the server's error text to a [ServerAccountError]: GenTube sync server (handlers.rs,
 * checked) and Piped ("Incorrect credentials!", "…already taken.", from memory, not checked).
 */
fun serverAccountError(message: String?): ServerAccountError {
    val text = message?.trim()?.lowercase().orEmpty()
    return when {
        "invalid accountname or password" in text || "incorrect credentials" in text ->
            ServerAccountError.WRONG_CREDENTIALS
        "already taken" in text -> ServerAccountError.NAME_TAKEN
        "password too short" in text -> ServerAccountError.PASSWORD_TOO_SHORT
        "data breach" in text -> ServerAccountError.PASSWORD_BREACHED
        "registration is disabled" in text -> ServerAccountError.REGISTRATION_DISABLED
        else -> ServerAccountError.UNKNOWN
    }
}
