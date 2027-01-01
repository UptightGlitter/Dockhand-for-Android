package com.dockhand.mobile.data.network

import kotlinx.serialization.Serializable
import okhttp3.HttpUrl
import okhttp3.Response
import java.net.URI
import java.util.UUID

@Serializable
data class DockhandCustomHeader(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "",
    val value: String = ""
) {
    val normalizedName: String get() = name.trim()
    val normalizedValue: String get() = value.trim()

    override fun toString(): String = "$normalizedName: <redacted>"
}

enum class DockhandCustomHeaderIssue(val message: String) {
    EMPTY_NAME("Header name is required."),
    INVALID_NAME_CHARACTERS("Header name contains invalid characters."),
    NAME_TOO_LONG("Header name is too long."),
    RESERVED_NAME("This header is managed by the app."),
    DUPLICATE_NAME("Duplicate header name."),
    EMPTY_VALUE("Header value is required."),
    INVALID_VALUE_CHARACTERS("Header value contains invalid control characters."),
    VALUE_TOO_LONG("Header value is too long.")
}

object DockhandCustomHeaderValidator {
    const val MAXIMUM_NAME_LENGTH = 128
    const val MAXIMUM_VALUE_LENGTH = 8192
    const val MAXIMUM_HEADER_COUNT = 20

    private val reservedNames = setOf(
        "accept",
        "accept-encoding",
        "authorization",
        "connection",
        "content-encoding",
        "content-length",
        "content-type",
        "expect",
        "host",
        "keep-alive",
        "origin",
        "range",
        "te",
        "trailer",
        "transfer-encoding",
        "upgrade",
        "www-authenticate"
    )

    private val reservedPrefixes = listOf("proxy-", "sec-")
    private val tokenChars = Regex("^[!#$%&'*+\\-.^_`|~0-9A-Za-z]+$")

    fun isReserved(name: String): Boolean {
        val lower = name.trim().lowercase()
        return lower in reservedNames || reservedPrefixes.any { lower.startsWith(it) }
    }

    fun nameIssue(name: String): DockhandCustomHeaderIssue? {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return DockhandCustomHeaderIssue.EMPTY_NAME
        if (trimmed.length > MAXIMUM_NAME_LENGTH) return DockhandCustomHeaderIssue.NAME_TOO_LONG
        if (!tokenChars.matches(trimmed)) return DockhandCustomHeaderIssue.INVALID_NAME_CHARACTERS
        if (isReserved(trimmed)) return DockhandCustomHeaderIssue.RESERVED_NAME
        return null
    }

    fun valueIssue(value: String): DockhandCustomHeaderIssue? {
        val trimmed = value.trim()
        if (trimmed.isEmpty()) return DockhandCustomHeaderIssue.EMPTY_VALUE
        if (trimmed.toByteArray(Charsets.UTF_8).size > MAXIMUM_VALUE_LENGTH) {
            return DockhandCustomHeaderIssue.VALUE_TOO_LONG
        }
        val invalid = trimmed.any { ch ->
            val code = ch.code
            (code < 0x20 && ch != '\t') || code == 0x7F || code > 0xFF
        }
        return if (invalid) DockhandCustomHeaderIssue.INVALID_VALUE_CHARACTERS else null
    }

    fun issues(headers: List<DockhandCustomHeader>): Map<String, DockhandCustomHeaderIssue> {
        val result = mutableMapOf<String, DockhandCustomHeaderIssue>()
        val seen = mutableSetOf<String>()
        for (header in headers) {
            val nIssue = nameIssue(header.name)
            if (nIssue != null) {
                result[header.id] = nIssue
                continue
            }
            val lower = header.normalizedName.lowercase()
            if (!seen.add(lower)) {
                result[header.id] = DockhandCustomHeaderIssue.DUPLICATE_NAME
                continue
            }
            val vIssue = valueIssue(header.value)
            if (vIssue != null) {
                result[header.id] = vIssue
            }
        }
        return result
    }

    fun sanitized(headers: List<DockhandCustomHeader>): List<DockhandCustomHeader> {
        val map = issues(headers)
        return headers
            .filter { map[it.id] == null }
            .map { DockhandCustomHeader(id = it.id, name = it.normalizedName, value = it.normalizedValue) }
    }
}

enum class DockhandCustomHeaderPreset(
    val displayName: String,
    val headerNames: List<String>
) {
    PANGOLIN("Pangolin", listOf("P-Access-Token-Id", "P-Access-Token")),
    CLOUDFLARE_ACCESS("Cloudflare Access", listOf("CF-Access-Client-Id", "CF-Access-Client-Secret"));

    fun makeHeaders(): List<DockhandCustomHeader> =
        headerNames.map { DockhandCustomHeader(name = it, value = "") }
}

sealed class DockhandProxyChallengeError : Exception() {
    data class Redirect(val statusCode: Int, val host: String?) : DockhandProxyChallengeError()
    data object ProxyAuthenticationRequired : DockhandProxyChallengeError()
    data class WebPage(val statusCode: Int) : DockhandProxyChallengeError()
    data class AccessDenied(val statusCode: Int) : DockhandProxyChallengeError()
}

object DockhandProxyChallenge {
    private val proxyDenialHeaders = listOf("cf-access-domain", "cf-access-aud")

    fun detect(
        statusCode: Int,
        contentType: String?,
        location: String?,
        headerValue: (String) -> String? = { null }
    ): DockhandProxyChallengeError? {
        if (statusCode in 300..399) {
            val host = location?.let { runCatching { URI(it).host }.getOrNull() }
            return DockhandProxyChallengeError.Redirect(statusCode, host)
        }
        if (statusCode == 407) return DockhandProxyChallengeError.ProxyAuthenticationRequired
        if ((statusCode == 401 || statusCode == 403) && proxyDenialHeaders.any { headerValue(it) != null }) {
            return DockhandProxyChallengeError.AccessDenied(statusCode)
        }
        if (contentType?.lowercase()?.contains("text/html") == true) {
            return DockhandProxyChallengeError.WebPage(statusCode)
        }
        return null
    }

    fun detect(response: Response?): DockhandProxyChallengeError? {
        if (response == null) return null
        return detect(
            statusCode = response.code,
            contentType = response.header("Content-Type"),
            location = response.header("Location"),
            headerValue = { response.header(it) }
        )
    }
}

object DockhandRedirectPolicy {
    fun allows(original: HttpUrl, destination: HttpUrl): Boolean {
        return original.scheme.equals(destination.scheme, ignoreCase = true) &&
            original.host.equals(destination.host, ignoreCase = true) &&
            original.port == destination.port
    }
}

object DockhandToken {
    fun normalized(raw: String): String =
        raw.trim().removePrefix("Bearer ").removePrefix("bearer ").trim()
}
