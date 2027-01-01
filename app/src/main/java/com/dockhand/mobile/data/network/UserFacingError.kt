package com.dockhand.mobile.data.network

import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException
import kotlinx.coroutines.CancellationException

enum class DockhandConnectionStage {
    HEALTH,
    ENVIRONMENTS,
    SELECTED_ENVIRONMENT
}

class DockhandConnectionStageError(
    val stage: DockhandConnectionStage,
    val underlying: Throwable
) : Exception(underlying.message, underlying)

sealed class DockhandServiceError(override val message: String? = null) : Exception(message) {
    data object InvalidResponse : DockhandServiceError("Invalid response from Dockhand")
    data class LogsUnavailable(val reason: String?) : DockhandServiceError(reason)
    data class Message(val detail: String) : DockhandServiceError(detail)
    data class UnexpectedStatus(val code: Int) : DockhandServiceError("Dockhand returned status $code")
}

object DockhandUserFacingErrorFormatter {
    fun isCancellation(error: Throwable): Boolean =
        error is CancellationException || error.cause is CancellationException

    fun message(error: Throwable): String {
        val challenge = findProxyChallenge(error)
        if (challenge != null) return formatChallenge(challenge)

        if (error is DockhandConnectionStageError) {
            val detail = message(error.underlying)
            return when (error.stage) {
                DockhandConnectionStage.HEALTH ->
                    "Could not validate Dockhand at this address. $detail"
                DockhandConnectionStage.ENVIRONMENTS ->
                    "Dockhand is online, but its environments could not be loaded. $detail"
                DockhandConnectionStage.SELECTED_ENVIRONMENT -> {
                    if (isTransportFailure(error.underlying)) {
                        "Dockhand is online, but the selected Docker environment could not be reached. Check the environment or Hawser connection."
                    } else {
                        "Dockhand is online, but data could not be loaded from the selected environment. $detail"
                    }
                }
            }
        }

        if (error is DockhandServiceError) {
            return formatServiceError(error)
        }

        return when (error) {
            is SocketTimeoutException, is InterruptedIOException ->
                "Could not connect to Dockhand. Check that the server is online and that your network or VPN is connected."
            is UnknownHostException ->
                "Could not find the Dockhand server. Check the server address in Settings."
            is ConnectException, is NoRouteToHostException ->
                "Could not reach the Dockhand server. Check that it is online and reachable from this network."
            is SSLException ->
                "The secure connection to Dockhand failed. Check the server certificate or URL."
            else -> {
                val raw = error.message?.trim().orEmpty()
                if (raw.isEmpty()) "Something went wrong. Try again in a moment." else raw
            }
        }
    }

    private fun isTransportFailure(error: Throwable): Boolean =
        error is SocketTimeoutException ||
            error is UnknownHostException ||
            error is ConnectException ||
            error is NoRouteToHostException ||
            error is SSLException

    private fun findProxyChallenge(error: Throwable?): DockhandProxyChallengeError? {
        var cur = error
        while (cur != null) {
            if (cur is DockhandProxyChallengeError) return cur
            if (cur is DockhandConnectionStageError) return findProxyChallenge(cur.underlying)
            cur = cur.cause
        }
        return null
    }

    private fun formatChallenge(challenge: DockhandProxyChallengeError): String = when (challenge) {
        is DockhandProxyChallengeError.Redirect -> {
            if (!challenge.host.isNullOrBlank()) {
                "A reverse proxy in front of Dockhand tried to redirect to a sign-in page (${challenge.host}). Check this server's custom headers in Settings."
            } else {
                "A reverse proxy in front of Dockhand tried to redirect the request. Check the server address and this server's custom headers in Settings."
            }
        }
        is DockhandProxyChallengeError.ProxyAuthenticationRequired ->
            "The proxy in front of Dockhand requires authentication. Check this server's custom headers in Settings."
        is DockhandProxyChallengeError.AccessDenied ->
            "The reverse proxy in front of Dockhand rejected the request. The custom headers may be missing, wrong, expired or not allowed by the proxy policy. Check them in Settings."
        is DockhandProxyChallengeError.WebPage ->
            "The server returned a web page instead of the Dockhand API. A reverse proxy may be asking you to sign in, or the address may be wrong. Check the address and custom headers in Settings."
    }

    private fun formatServiceError(error: DockhandServiceError): String = when (error) {
        is DockhandServiceError.InvalidResponse ->
            "Dockhand sent a response the app could not read. Try again or update the server."
        is DockhandServiceError.LogsUnavailable -> {
            val suffix = error.reason?.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
            "Dockhand cannot read logs for this container. Its logging driver may not support reading.$suffix"
        }
        is DockhandServiceError.Message ->
            error.detail.trim().ifEmpty { "Dockhand could not complete the request." }
        is DockhandServiceError.UnexpectedStatus -> when (error.code) {
            401, 403 -> "Dockhand rejected the token. It may be expired, revoked, or missing the required permissions."
            404 -> "Dockhand could not find the requested resource. Refresh and try again."
            408, 504 -> "Dockhand took too long to respond. Check the server connection and try again."
            in 500..599 -> "Dockhand reported a server error. Try again in a moment."
            else -> "Dockhand could not complete the request. Try again in a moment."
        }
    }
}

val Throwable.dockhandUserFacingMessage: String
    get() = DockhandUserFacingErrorFormatter.message(this)

val Throwable.isDockhandCancellation: Boolean
    get() = DockhandUserFacingErrorFormatter.isCancellation(this)
