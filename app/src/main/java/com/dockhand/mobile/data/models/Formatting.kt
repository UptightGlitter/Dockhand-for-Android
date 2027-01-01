package com.dockhand.mobile.data.models

import org.yaml.snakeyaml.Yaml
import java.net.URI
import java.text.DecimalFormat
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale

data class PublishedPortAccess(
    val label: String,
    val destinationUrl: String?
)

object DockhandServerAddress {
    fun normalizedUrl(value: String): String? {
        val trimmed = value.trim()
        if (trimmed.isEmpty()) return null
        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase() ?: return null
        if (scheme != "http" && scheme != "https") return null
        val host = uri.host?.takeIf { it.isNotEmpty() } ?: return null
        if (uri.userInfo != null || uri.query != null || uri.fragment != null) return null
        val portPart = if (uri.port != -1) ":${uri.port}" else ""
        val rawPath = uri.rawPath.orEmpty().trim('/')
        val pathPart = if (rawPath.isEmpty()) "" else "/$rawPath"
        return "$scheme://$host$portPart$pathPart"
    }

    fun hostOf(url: String?): String? {
        if (url.isNullOrBlank()) return null
        return runCatching { URI(url).host }.getOrNull()?.takeIf { it.isNotBlank() }
    }
}

fun String.isSearchMatch(fields: List<String>): Boolean {
    val q = trim()
    if (q.isEmpty()) return true
    return fields.any { it.contains(q, ignoreCase = true) }
}

val String.normalizedDockhandState: String
    get() = trim().lowercase()

val String.dockhandStateLabel: String
    get() = when (normalizedDockhandState) {
        "running" -> "Running"
        "restarting" -> "Restarting"
        "paused" -> "Paused"
        "created" -> "Created"
        "exited" -> "Exited"
        "stopped" -> "Stopped"
        "dead" -> "Dead"
        "removing" -> "Removing"
        "partial" -> "Partial"
        else -> replaceFirstChar { it.uppercase() }
    }

val String.connectionTypeLabel: String
    get() = when (normalizedDockhandState) {
        "socket" -> "Socket"
        "http" -> "HTTP"
        "https" -> "HTTPS"
        "tcp" -> "TCP"
        else -> replace('-', ' ')
    }

val String.dockhandStateRank: Int
    get() = when (normalizedDockhandState) {
        "running" -> 0
        "restarting" -> 1
        "paused" -> 2
        "created" -> 3
        "exited", "stopped" -> 4
        "dead" -> 5
        "removing" -> 6
        else -> 7
    }

fun Long.formatBytes(): String {
    if (this <= 0L) return "0 B"
    val units = arrayOf("B", "KB", "MB", "GB", "TB", "PB")
    var value = this.toDouble()
    var unitIdx = 0
    while (value >= 1024.0 && unitIdx < units.lastIndex) {
        value /= 1024.0
        unitIdx++
    }
    val pattern = if (unitIdx == 0) "0" else if (value >= 100) "0" else if (value >= 10) "0.#" else "0.##"
    return "${DecimalFormat(pattern).format(value)} ${units[unitIdx]}"
}

fun Double.formatPercent(): String = String.format(Locale.US, "%.1f%%", this)

fun Int.coresText(): String = if (this == 1) "1 core" else "$this cores"
fun Int.servicesText(): String = if (this == 1) "1 service" else "$this services"
fun Int.containersText(): String = if (this == 1) "1 container" else "$this containers"

val DockhandEnvironment.hostSummary: String
    get() = when {
        connectionType == "socket" -> socketPath
        !host.isNullOrBlank() -> "$host:$port"
        else -> socketPath
    }

val DockhandEnvironment.metadataChips: List<String>
    get() = buildList {
        add(hostSummary)
        add(connectionType.replace('-', ' '))
        if (!publicIp.isNullOrBlank()) add(publicIp)
        if (!timezone.isNullOrBlank()) add(timezone)
    }

fun DockhandEnvironment.publishedPortUrl(port: Int): String? {
    val ip = publicIp?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val scheme = if (port in setOf(443, 8443, 9443)) "https" else "http"
    val cleanHost = ip.trim('[', ']')
    val formattedHost = if (cleanHost.contains(':')) "[$cleanHost]" else cleanHost
    return "$scheme://$formattedHost:$port"
}

fun DockhandContainer.canPerform(action: ContainerAction): Boolean {
    val s = state.normalizedDockhandState
    return when (action) {
        ContainerAction.START -> s != "running" && s != "restarting"
        ContainerAction.STOP -> s == "running" || s == "paused" || s == "restarting"
        ContainerAction.RESTART -> s == "running" || s == "paused" || s == "restarting"
        ContainerAction.PAUSE -> s == "running"
        ContainerAction.UNPAUSE -> s == "paused"
    }
}

val DockhandContainer.canOpenShell: Boolean
    get() = state.normalizedDockhandState == "running"

fun DockhandContainer.publishedPortAccesses(environment: DockhandEnvironment?): List<PublishedPortAccess> =
    ports.mapNotNull { port ->
        val pub = port.publicPort ?: return@mapNotNull null
        PublishedPortAccess(
            label = "$pub:${port.privatePort}",
            destinationUrl = environment?.publishedPortUrl(pub)
        )
    }

val DockhandContainer.primaryPortLabel: String
    get() = publishedPortAccesses(null).firstOrNull()?.label ?: "No ports"

val DockhandContainer.networkSummary: String
    get() = networks.entries
        .map { (name, info) ->
            val ip = info.ipAddress
            if (!ip.isNullOrBlank()) "$name $ip" else name
        }
        .sorted()
        .joinToString(" · ")

val StackSummary.servicesCount: Int get() = containerDetails.size
val StackSummary.isGitStack: Boolean get() = sourceType?.trim()?.lowercase() == "git"

fun StackSummary.canPerform(action: StackAction): Boolean {
    val hasActive = containerDetails.any {
        val s = it.state.normalizedDockhandState
        s == "running" || s == "paused" || s == "restarting"
    }
    val norm = status.normalizedDockhandState
    return when (action) {
        StackAction.START -> !hasActive && norm != "running"
        StackAction.STOP -> hasActive
        StackAction.RESTART -> hasActive
        StackAction.DOWN -> norm == "running" || norm == "stopped" || norm == "exited"
        StackAction.REDEPLOY -> true
    }
}

fun StackContainerDetail.canPerform(action: ContainerAction): Boolean {
    val s = state.normalizedDockhandState
    return when (action) {
        ContainerAction.START -> s != "running" && s != "restarting"
        ContainerAction.STOP -> s == "running" || s == "paused" || s == "restarting"
        ContainerAction.RESTART -> s == "running" || s == "paused" || s == "restarting"
        ContainerAction.PAUSE -> s == "running"
        ContainerAction.UNPAUSE -> s == "paused"
    }
}

val StackContainerDetail.canOpenShell: Boolean
    get() = state.normalizedDockhandState == "running"

fun StackContainerDetail.publishedPortAccesses(environment: DockhandEnvironment?): List<PublishedPortAccess> =
    ports.mapNotNull { port ->
        val pub = port.publicPort ?: return@mapNotNull null
        val label = when {
            !port.display.isNullOrBlank() -> port.display.trim()
            port.privatePort != null -> "$pub:${port.privatePort}"
            else -> pub.toString()
        }
        PublishedPortAccess(label = label, destinationUrl = environment?.publishedPortUrl(pub))
    }

val StackContainerDetail.primaryPortLabel: String
    get() = publishedPortAccesses(null).firstOrNull()?.label ?: "No ports"

val StackContainerDetail.networkSummary: String
    get() = networks.mapNotNull { net ->
        val name = net.name?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
        val ip = net.ipAddress
        if (!ip.isNullOrBlank()) "$name $ip" else name
    }.sorted().joinToString(" · ")

val ImageSummary.displayName: String
    get() = repoTags?.firstOrNull() ?: tags?.firstOrNull() ?: id

val ImageSummary.shortId: String
    get() = id.removePrefix("sha256:").take(12)

val ImageSummary.isUnused: Boolean
    get() = containers == 0

val ImageSummary.allTags: List<String>
    get() = (repoTags ?: tags).orEmpty().sorted()

val ImageSummary.allDigests: List<String>
    get() = repoDigests.orEmpty().sorted()

val ImageSummary.labelPairs: List<Pair<String, String>>
    get() = labels.orEmpty().entries.map { it.key to it.value }.sortedBy { it.first.lowercase() }

val ImageSummary.createdAtText: String
    get() = runCatching {
        val formatter = SimpleDateFormat("d MMM yyyy 'at' HH:mm", Locale.US)
        formatter.format(Date(created * 1000L))
    }.getOrDefault("")

val ImageSummary.repositoryKey: String
    get() {
        val ref = allTags.firstOrNull()
        if (ref != null) {
            val slash = ref.lastIndexOf('/')
            val colon = ref.lastIndexOf(':')
            if (colon != -1 && colon > slash) return ref.substring(0, colon)
            return ref
        }
        val digest = allDigests.firstOrNull()
        if (digest != null) {
            val at = digest.indexOf('@')
            if (at > 0) return digest.substring(0, at)
        }
        return id
    }

sealed interface ContainerListFilter {
    val title: String
    fun matches(container: DockhandContainer): Boolean

    data object All : ContainerListFilter {
        override val title: String = "All states"
        override fun matches(container: DockhandContainer): Boolean = true
    }

    data class State(val value: String) : ContainerListFilter {
        override val title: String = value.dockhandStateLabel
        override fun matches(container: DockhandContainer): Boolean =
            container.state.normalizedDockhandState == value.normalizedDockhandState
    }

    data object Stopped : ContainerListFilter {
        override val title: String = "Stopped"
        override fun matches(container: DockhandContainer): Boolean =
            container.state.normalizedDockhandState in setOf("exited", "stopped")
    }

    data object Unhealthy : ContainerListFilter {
        override val title: String = "Unhealthy"
        override fun matches(container: DockhandContainer): Boolean =
            container.health?.normalizedDockhandState == "unhealthy"
    }
}

sealed interface DockhandStateFilter {
    val title: String
    fun matches(state: String): Boolean

    data object All : DockhandStateFilter {
        override val title: String = "All states"
        override fun matches(state: String): Boolean = true
    }

    data class State(val value: String) : DockhandStateFilter {
        override val title: String = value.dockhandStateLabel
        override fun matches(state: String): Boolean =
            state.normalizedDockhandState == value.normalizedDockhandState
    }
}

fun String.formatIsoTimestamp(): String {
    val instant = parseDockhandInstant() ?: return this
    return DateTimeFormatter.ofPattern("MMM d, HH:mm", Locale.US)
        .withZone(ZoneId.systemDefault())
        .format(instant)
}

fun String.parseDockhandInstant(): Instant? {
    val trimmed = trim()
    if (trimmed.isEmpty()) return null
    return runCatching { Instant.parse(trimmed) }.getOrNull()
        ?: runCatching { OffsetDateTime.parse(trimmed).toInstant() }.getOrNull()
        ?: runCatching { Instant.parse(trimmed.replace(' ', 'T') + "Z") }.getOrNull()
}

fun Long.formatTimeClock(): String =
    DateTimeFormatter.ofPattern("HH:mm:ss", Locale.US)
        .withZone(ZoneId.systemDefault())
        .format(Instant.ofEpochMilli(this))

object StackEditorValidator {
    private val stackNameRegex = Regex("^[a-z0-9][a-z0-9_-]*$")
    private val envKeyRegex = Regex("^[A-Za-z_][A-Za-z0-9_]*$")

    fun validateNewStack(name: String, compose: String, env: String, existingNames: List<String>) {
        if (!stackNameRegex.matches(name)) {
            throw IllegalArgumentException("Use lowercase letters, numbers, hyphens or underscores. Start with a letter or number.")
        }
        if (existingNames.any { it.equals(name, ignoreCase = true) }) {
            throw IllegalArgumentException("A stack with this name already exists in this environment.")
        }
        validateCompose(compose)
        val parsed = Yaml().load<Any>(compose)
        val root = parsed as? Map<*, *>
        val services = root?.get("services") as? Map<*, *>
        if (services.isNullOrEmpty() || !services.values.all { it is Map<*, *> }) {
            throw IllegalArgumentException("Compose must contain a non-empty services mapping.")
        }
        validateEnv(env)
    }

    fun validateCompose(text: String) {
        if (text.trim().isEmpty()) {
            throw IllegalArgumentException("Compose file cannot be empty.")
        }
        try {
            Yaml().load<Any>(text)
        } catch (e: Exception) {
            throw IllegalArgumentException("Invalid YAML: ${e.message ?: "Parse error"}")
        }
    }

    fun validateEnv(text: String) {
        text.lines().forEachIndexed { idx, rawLine ->
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("#")) return@forEachIndexed
            val body = if (trimmed.startsWith("export ")) trimmed.removePrefix("export ") else trimmed
            val eqIdx = body.indexOf('=')
            if (eqIdx == -1) {
                throw IllegalArgumentException("Invalid .env on line ${idx + 1}: Missing '=' separator")
            }
            val key = body.substring(0, eqIdx).trim()
            if (!envKeyRegex.matches(key)) {
                throw IllegalArgumentException("Invalid .env on line ${idx + 1}: Invalid variable name '$key'")
            }
        }
    }
}

object ContainerLogFormatter {
    private val leadingTimestampRegex = Regex(
        """^\[?(\d{4}-\d{2}-\d{2}[ T]\d{2}:\d{2}:\d{2}(?:[.,]\d+)?(?:Z| ?[+-]\d{2}:?\d{2})?)]?"""
    )
    private val ansiRegex = Regex("\u001B\\[[0-?]*[ -/]*[@-~]")

    private data class Entry(
        val timestamp: Instant?,
        val originalIndex: Int,
        val lines: MutableList<String>
    )

    fun orderedLatestFirst(rawLogs: String): String {
        val cleaned = rawLogs.replace(ansiRegex, "")
        val lines = cleaned.lines().dropLastWhile { it.isEmpty() }
        if (lines.isEmpty()) return ""

        val entries = mutableListOf<Entry>()
        for (line in lines) {
            val ts = parseTimestamp(line)
            if (ts != null) {
                entries.add(Entry(ts, entries.size, mutableListOf(line)))
            } else if (entries.isEmpty()) {
                entries.add(Entry(null, entries.size, mutableListOf(line)))
            } else {
                entries.last().lines.add(line)
            }
        }

        if (entries.none { it.timestamp != null }) {
            return lines.asReversed().joinToString("\n")
        }

        return entries.sortedWith { a, b ->
            when {
                a.timestamp != null && b.timestamp != null -> {
                    val cmp = b.timestamp.compareTo(a.timestamp)
                    if (cmp != 0) cmp else a.originalIndex.compareTo(b.originalIndex)
                }
                a.timestamp != null -> -1
                b.timestamp != null -> 1
                else -> a.originalIndex.compareTo(b.originalIndex)
            }
        }.flatMap { it.lines }.joinToString("\n")
    }

    private fun parseTimestamp(line: String): Instant? {
        val match = leadingTimestampRegex.find(line) ?: return null
        var ts = match.groupValues[1].replace(',', '.')
        if (ts.length > 10 && ts[10] == ' ') {
            ts = ts.substring(0, 10) + "T" + ts.substring(11)
        }
        ts = ts.replace(Regex(""" (?=[+-]\d{2}:?\d{2}$)"""), "")
        if (Regex("""[+-]\d{4}$""").containsMatchIn(ts)) {
            ts = ts.dropLast(2) + ":" + ts.takeLast(2)
        }
        if (!ts.endsWith("Z") && !Regex("""[+-]\d{2}:\d{2}$""").containsMatchIn(ts)) {
            ts += "Z"
        }
        return runCatching { Instant.parse(ts) }.getOrNull()
            ?: runCatching { OffsetDateTime.parse(ts).toInstant() }.getOrNull()
    }
}
