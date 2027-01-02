package com.dockhand.mobile.data.models

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class DockhandServerProfile(
    val id: String,
    val name: String,
    val baseURL: String
)

data class DockhandConnectionScope(
    val profileId: String? = null,
    val environmentId: Int? = null,
    val revision: Int = 0
)

@Serializable
data class DockhandEnvironment(
    val id: Int,
    val name: String,
    val host: String? = null,
    val port: Int = 0,
    @SerialName("protocol") val protocol: String = "http",
    val icon: String = "globe",
    val collectActivity: Boolean = false,
    val collectMetrics: Boolean = false,
    val highlightChanges: Boolean = false,
    val connectionType: String = "socket",
    val socketPath: String = "",
    val publicIp: String? = null,
    val timezone: String? = null,
    val updateCheckEnabled: Boolean? = null,
    val updateCheckAutoUpdate: Boolean? = null,
    val imagePruneEnabled: Boolean? = null,
    val createdAt: String = "",
    val updatedAt: String? = null
)

@Serializable
data class ContainerPort(
    @SerialName("IP") val ip: String? = null,
    @SerialName("PrivatePort") val privatePort: Int = 0,
    @SerialName("PublicPort") val publicPort: Int? = null,
    @SerialName("Type") val type: String = "tcp"
)

@Serializable
data class NetworkInfo(
    val ipAddress: String? = null
)

@Serializable
data class MountInfo(
    val type: String? = null,
    val source: String? = null,
    val destination: String? = null,
    val mode: String? = null,
    val rw: Boolean? = null
)

@Serializable
data class DockhandContainer(
    val id: String,
    val name: String,
    val image: String = "",
    val state: String = "",
    val status: String = "",
    val created: Long = 0,
    val health: String? = null,
    val restartCount: Int? = null,
    val exitCode: Int? = null,
    val command: String? = null,
    val systemContainer: String? = null,
    val ports: List<ContainerPort> = emptyList(),
    val networks: Map<String, NetworkInfo> = emptyMap(),
    val mounts: List<MountInfo> = emptyList(),
    val labels: Map<String, String> = emptyMap()
)

@Serializable
data class ImageSummary(
    val id: String,
    val repoTags: List<String>? = null,
    val tags: List<String>? = null,
    val repoDigests: List<String>? = null,
    val size: Long = 0,
    val virtualSize: Long = 0,
    val created: Long = 0,
    val labels: Map<String, String>? = null,
    val containers: Int = 0
)

@Serializable
data class StackLabelTag(
    val name: String,
    val color: String? = null
)

@Serializable
data class StackPort(
    val publicPort: Int? = null,
    val privatePort: Int? = null,
    val type: String? = null,
    val display: String? = null
)

@Serializable
data class StackNetwork(
    val name: String? = null,
    val ipAddress: String? = null
)

@Serializable
data class StackContainerDetail(
    val id: String,
    val name: String,
    val service: String = "",
    val state: String = "",
    val status: String = "",
    val image: String = "",
    val health: String? = null,
    val created: Long? = null,
    val ports: List<StackPort> = emptyList(),
    val networks: List<StackNetwork> = emptyList(),
    val labels: Map<String, String> = emptyMap()
)

@Serializable
data class StackSummary(
    val name: String,
    val containers: List<String> = emptyList(),
    val containerDetails: List<StackContainerDetail> = emptyList(),
    val status: String = "",
    val sourceType: String? = null,
    val labelTags: List<StackLabelTag>? = null
)

@Serializable
data class StackComposeDocument(
    val content: String? = null,
    val stackDir: String? = null,
    val composePath: String? = null,
    val envPath: String? = null,
    val suggestedEnvPath: String? = null,
    val needsFileLocation: Boolean? = null,
    val error: String? = null
)

@Serializable
data class RawEnvDocument(
    val content: String = "",
    val noEnvFile: Boolean? = null
)

data class StackEditorDocument(
    val composeContent: String = "",
    val envContent: String = "",
    val composePath: String? = null,
    val envPath: String? = null,
    val suggestedEnvPath: String? = null,
    val needsFileLocation: Boolean = false,
    val noEnvFile: Boolean = false,
    val composeError: String? = null
)

data class StackEnvVariable(
    val key: String,
    val value: String,
    val isSecret: Boolean
)

@Serializable
data class DashboardEnvironmentSnapshot(
    val id: Int,
    val name: String,
    val port: Int = 0,
    val icon: String = "globe",
    val socketPath: String = "",
    val collectActivity: Boolean = false,
    val collectMetrics: Boolean = false,
    val scannerEnabled: Boolean = false,
    val updateCheckEnabled: Boolean = false,
    val updateCheckAutoUpdate: Boolean = false,
    val connectionType: String = "unknown",
    val online: Boolean = false,
    val containers: Containers = Containers(),
    val images: Images = Images(),
    val volumes: Volumes = Volumes(),
    val containersSize: Long = 0,
    val buildCacheSize: Long = 0,
    val networks: Networks = Networks(),
    val stacks: Stacks = Stacks(),
    val metrics: Metrics = Metrics(),
    val events: Events = Events()
) {
    @Serializable
    data class Containers(
        val total: Int = 0,
        val running: Int = 0,
        val stopped: Int = 0,
        val paused: Int = 0,
        val restarting: Int = 0,
        val unhealthy: Int = 0,
        val pendingUpdates: Int = 0
    )

    @Serializable
    data class Images(val total: Int = 0, val totalSize: Long = 0)

    @Serializable
    data class Volumes(val total: Int = 0, val totalSize: Long = 0)

    @Serializable
    data class Networks(val total: Int = 0)

    @Serializable
    data class Stacks(
        val total: Int = 0,
        val running: Int = 0,
        val partial: Int = 0,
        val stopped: Int = 0
    )

    @Serializable
    data class Metrics(
        val cpuPercent: Double = 0.0,
        val memoryPercent: Double = 0.0,
        val memoryUsed: Long = 0,
        val memoryTotal: Long = 0
    )

    @Serializable
    data class Events(val total: Int = 0, val today: Int = 0)
}

@Serializable
data class DashboardHostSnapshot(
    val dockhand: Dockhand? = null,
    val docker: Docker = Docker(),
    val host: Host = Host()
) {
    @Serializable
    data class Dockhand(
        val version: String? = null,
        val build: String? = null,
        val commit: String? = null,
        val runtime: String? = null,
        val database: String? = null
    )

    @Serializable
    data class Docker(
        val version: String = "Unknown",
        val apiVersion: String = "Unknown",
        val os: String = "Unknown",
        val arch: String = "Unknown",
        val kernelVersion: String = "Unknown",
        val serverVersion: String = "Unknown",
        val connectionType: String = "unknown",
        val socketPath: String? = null
    )

    @Serializable
    data class Host(
        val name: String = "Unknown",
        val cpus: Int = 0,
        val memory: Long = 0,
        val storageDriver: String = "Unknown"
    )
}

@Serializable
data class CachedDashboardSnapshot(
    val snapshot: DashboardEnvironmentSnapshot,
    val host: DashboardHostSnapshot? = null,
    val lastUpdatedEpochMs: Long
)

data class DockhandChangelogRelease(
    val version: String,
    val date: String? = null,
    val changes: List<Change> = emptyList()
) {
    data class Change(val type: String?, val text: String)

    companion object {
        fun supportsChangelog(version: String?): Boolean = supports(version, 4)
        fun supportsContainerNotes(version: String?): Boolean = supports(version, 43)

        private fun supports(version: String?, minimumPatch: Int): Boolean {
            val raw = version?.trim() ?: return false
            val unprefixed = raw.removePrefix("v")
            val core = unprefixed.substringBefore("-").substringBefore("+")
            val parts = core.split(".")
            if (parts.size != 3 || parts.any { it.isEmpty() || !it.all(Char::isDigit) }) return false
            val major = parts[0].toIntOrNull() ?: return false
            val minor = parts[1].toIntOrNull() ?: return false
            val patch = parts[2].toIntOrNull() ?: return false
            if (major != 1) return major > 1
            if (minor != 0) return minor > 0
            return patch > minimumPatch || (patch == minimumPatch && !unprefixed.contains("-"))
        }
    }
}

@Serializable
data class ContainerReleaseNotes(
    val changelogUrl: String? = null,
    val notes: List<Note> = emptyList()
) {
    @Serializable
    data class Note(
        val version: String = "",
        val name: String? = null,
        val body: String? = null,
        val url: String = ""
    )

    val hasContent: Boolean
        get() = !changelogUrl.isNullOrBlank() || notes.isNotEmpty()
}

data class PendingContainerUpdate(
    val containerId: String,
    val containerName: String,
    val currentImage: String,
    val checkedAt: String? = null,
    val newerTags: List<String> = emptyList(),
    val hasImageUpdate: Boolean = true,
    val pinnedToDigest: Boolean = false
) {
    companion object {
        fun actionable(
            updates: List<PendingContainerUpdate>,
            liveContainerIds: Set<String>
        ): List<PendingContainerUpdate> = updates.filter {
            it.hasImageUpdate && !it.pinnedToDigest && it.containerId in liveContainerIds
        }
    }
}

@Serializable
data class ContainerUpdateCheckProgress(
    val checked: Int? = null,
    val total: Int? = null
)

@Serializable
data class ContainerUpdateCheckResult(
    val total: Int = 0,
    val updatesFound: Int = 0
)

sealed interface ContainerUpdateCheckOperation {
    data class Job(val jobId: String) : ContainerUpdateCheckOperation
    data class Completed(val result: ContainerUpdateCheckResult) : ContainerUpdateCheckOperation
}

@Serializable
data class ContainerUpdateCheckJobLine(
    val event: String? = null,
    val data: ContainerUpdateCheckProgress = ContainerUpdateCheckProgress()
)

@Serializable
data class ContainerUpdateCheckJobSnapshot(
    val status: String = "",
    val lines: List<ContainerUpdateCheckJobLine> = emptyList(),
    val result: ContainerUpdateCheckResult? = null
)

@Serializable
data class ContainerBatchUpdateProgress(
    val type: String = "",
    val containerId: String? = null,
    val containerName: String? = null,
    val step: String? = null,
    val message: String? = null,
    val error: String? = null,
    val pullStatus: String? = null,
    val pullProgress: String? = null,
    val summary: Summary? = null
) {
    @Serializable
    data class Summary(
        val total: Int = 0,
        val success: Int = 0,
        val failed: Int = 0,
        val blocked: Int? = null,
        val skipped: Int? = null
    )

    val isTerminalContainerStep: Boolean
        get() = step in setOf("done", "failed", "blocked", "skipped")

    val displayMessage: String
        get() {
            val stage = when (step) {
                "pulling" -> "Pulling image…"
                "scanning" -> "Scanning image…"
                "stopping" -> "Stopping container…"
                "removing" -> "Removing old container…"
                "creating" -> "Recreating container…"
                "starting" -> "Starting container…"
                "done" -> "Container updated"
                else -> return message ?: error ?: "Updating containers…"
            }
            return if (!containerName.isNullOrBlank()) "$containerName: $stage" else stage
        }
}

@Serializable
data class ContainerBatchUpdateResult(
    val containerId: String,
    val containerName: String,
    val success: Boolean,
    val error: String? = null
)

@Serializable
data class ContainerBatchUpdateSummary(
    val total: Int = 0,
    val success: Int = 0,
    val failed: Int = 0
)

@Serializable
data class ContainerBatchUpdateResponse(
    val success: Boolean = false,
    val results: List<ContainerBatchUpdateResult> = emptyList(),
    val summary: ContainerBatchUpdateSummary = ContainerBatchUpdateSummary()
) {
    val failureDetails: String?
        get() {
            val failures = results.filter { !it.success }
            if (failures.isEmpty()) return null
            return failures.joinToString("\n") { "${it.containerName}: ${it.error ?: "Update failed"}" }
        }
}

data class VolumeUsageSnapshot(val containerId: String, val containerName: String)

data class VolumeSnapshot(
    val name: String,
    val driver: String,
    val scope: String,
    val usedBy: List<VolumeUsageSnapshot>
)

data class NetworkUsageSnapshot(
    val containerId: String,
    val containerName: String,
    val ipv4Address: String
)

data class NetworkSnapshot(
    val id: String,
    val name: String,
    val driver: String,
    val scope: String,
    val isInternal: Boolean,
    val subnets: List<String>,
    val containers: List<NetworkUsageSnapshot>
)

data class ContainerEventSnapshot(
    val id: Int,
    val containerId: String,
    val containerName: String?,
    val image: String?,
    val action: String,
    val timestamp: String
)

data class ContainerActivitySnapshot(
    val events: List<ContainerEventSnapshot> = emptyList(),
    val total: Int = 0
)

data class BackupRetentionRule(val key: String, val value: Int)

data class BackupConfigSnapshot(
    val id: Int,
    val type: String,
    val targetName: String,
    val environmentId: Int?,
    val destinationId: Int,
    val enabled: Boolean,
    val stopBeforeBackup: Boolean,
    val schedule: String?,
    val lastBackupAt: String?,
    val lastBackupStatus: String?,
    val allVolumes: Boolean = true,
    val selectedVolumes: List<String> = emptyList(),
    val retention: List<BackupRetentionRule> = emptyList(),
    val tags: List<String> = emptyList()
)

data class BackupExecutionSnapshot(
    val id: Int,
    val triggeredBy: String?,
    val startedAt: String?,
    val durationMilliseconds: Long?,
    val status: String?,
    val errorMessage: String?,
    val snapshotShortId: String?,
    val dataAdded: Long?
)

data class BackupSnapshotSummary(
    val id: String,
    val shortId: String,
    val time: String?
)

data class BackupDestinationSnapshot(
    val id: Int,
    val name: String,
    val repository: String,
    val hostPath: String?,
    val lastTestAt: String?,
    val lastTestStatus: String?,
    val lastTestError: String?
)

data class BackupRunJobSnapshot(
    val status: String,
    val messages: List<String>,
    val resultStatus: String?,
    val resultDetail: String?
)

data class ImageScanDocument(
    val stage: String,
    val message: String,
    val progress: Int?,
    val results: List<String>
)

@Serializable
data class ImagePullProgressDetail(
    val current: Long? = null,
    val total: Long? = null
)

@Serializable
data class ImagePullProgressEvent(
    val id: String? = null,
    val status: String? = null,
    val progress: String? = null,
    val progressDetail: ImagePullProgressDetail? = null,
    val error: String? = null
)

@Serializable
data class ImagePullJobLine(
    val event: String? = null,
    val data: ImagePullProgressEvent = ImagePullProgressEvent()
)

@Serializable
data class ImagePullJobSnapshot(
    val status: String = "",
    val lines: List<ImagePullJobLine> = emptyList(),
    val result: ImagePullProgressEvent? = null
)

sealed interface ImagePullStartResult {
    data class Job(val jobId: String) : ImagePullStartResult
    data class Completed(val event: ImagePullProgressEvent) : ImagePullStartResult
}

data class StackDeployOptions(
    val pull: Boolean = true,
    val build: Boolean = false,
    val forceRecreate: Boolean = false
)

@Serializable
data class StackRedeployProgressEvent(
    val error: String? = null,
    val status: String? = null,
    val line: String? = null
)

@Serializable
data class StackRedeployJobLine(
    val event: String? = null,
    val data: StackRedeployProgressEvent = StackRedeployProgressEvent()
)

@Serializable
data class StackRedeployResult(
    val success: Boolean? = null,
    val status: String? = null,
    val output: String? = null,
    val error: String? = null
)

@Serializable
data class StackRedeployJobSnapshot(
    val status: String = "",
    val lines: List<StackRedeployJobLine> = emptyList(),
    val result: StackRedeployResult? = null
)

sealed interface StackRedeployStartResult {
    data class Job(val jobId: String) : StackRedeployStartResult
    data class Completed(val result: StackRedeployResult) : StackRedeployStartResult
}

@Serializable
data class GitStackDeployment(
    val id: Int,
    val stackName: String,
    val environmentId: Int? = null
)

@Serializable
data class StackTag(
    val id: Int,
    val name: String,
    val color: String
) {
    companion object {
        private val validRegex = Regex("^[a-zA-Z0-9 _./-]+$")

        fun normalized(raw: String): String? {
            val value = raw.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ")
            if (value.length !in 1..32 || !validRegex.matches(value)) return null
            return value
        }

        val palette: Map<String, Long> = linkedMapOf(
            "slate" to 0xFF64748B,
            "graphite" to 0xFF334155,
            "ruby" to 0xFFE11D48,
            "red" to 0xFFEF4444,
            "coral" to 0xFFFB7185,
            "orange" to 0xFFF97316,
            "amber" to 0xFFF59E0B,
            "gold" to 0xFFEAB308,
            "lime" to 0xFF84CC16,
            "green" to 0xFF22C55E,
            "emerald" to 0xFF10B981,
            "forest" to 0xFF15803D,
            "teal" to 0xFF14B8A6,
            "cyan" to 0xFF06B6D4,
            "sky" to 0xFF0EA5E9,
            "blue" to 0xFF3B82F6,
            "indigo" to 0xFF6366F1,
            "royal" to 0xFF4338CA,
            "violet" to 0xFF8B5CF6,
            "purple" to 0xFFA855F7,
            "grape" to 0xFF7E22CE,
            "fuchsia" to 0xFFD946EF,
            "magenta" to 0xFFC026D3,
            "pink" to 0xFFEC4899
        )

        fun colorHex(key: String): Long = palette[key] ?: 0xFF64748B
    }
}

data class StackTags(
    val catalog: List<StackTag> = emptyList(),
    val assignments: Map<String, List<Int>> = emptyMap()
) {
    fun visible(on: StackSummary): List<StackTag> {
        val ids = assignments[on.name].orEmpty().toSet()
        val result = catalog.filter { it.id in ids }.toMutableList()
        for (label in on.labelTags.orEmpty()) {
            if (result.any { it.name.equals(label.name, ignoreCase = true) }) continue
            val known = catalog.firstOrNull { it.name.equals(label.name, ignoreCase = true) }
            result.add(known ?: StackTag(id = -result.size - 1, name = label.name, color = label.color ?: "slate"))
        }
        return result.sortedBy { it.name.lowercase() }
    }
}

@Serializable
data class GitRepository(
    val id: Int,
    val name: String,
    val url: String,
    val branch: String,
    val credentialId: Int? = null
) {
    val host: String
        get() {
            if (url.startsWith("git@")) {
                val colon = url.indexOf(':')
                if (colon > 4) return url.substring(4, colon)
            }
            return runCatching { java.net.URI(url).host }.getOrNull()?.takeIf { it.isNotBlank() } ?: "Git"
        }

    companion object {
        private val sshScpRegex = Regex("^git@[a-zA-Z0-9._-]+:[a-zA-Z0-9_./-]+$")
        private val badBranchChars = Regex("[~^:?*\\[\\\\\\s\\p{Cntrl}]")

        fun validRemote(value: String): Boolean {
            if (value.isBlank() || value.any { it.isWhitespace() } || value.contains("\\") || value.contains("?") || value.contains("#")) {
                return false
            }
            if (sshScpRegex.matches(value)) return true
            val uri = runCatching { java.net.URI(value) }.getOrNull() ?: return false
            val scheme = uri.scheme?.lowercase() ?: return false
            if (scheme !in setOf("https", "ssh")) return false
            if (uri.host.isNullOrBlank()) return false
            val userInfo = uri.userInfo
            if (userInfo != null && (userInfo.contains(":") || scheme != "ssh")) return false
            val path = uri.path ?: return false
            return path.length > 1
        }

        fun validBranch(value: String): Boolean {
            if (value.isEmpty() || value.startsWith("-") || value.endsWith(".") || value == "@") return false
            if (value.contains("..") || value.contains("@{") || badBranchChars.containsMatchIn(value)) return false
            return value.split("/").all { it.isNotEmpty() && !it.startsWith(".") && !it.endsWith(".lock") }
        }
    }
}

@Serializable
data class GitCredentialChoice(
    val id: Int,
    val name: String
)

@Serializable
data class GitSource(
    val id: Int,
    val repositoryId: Int? = null,
    val environmentId: Int? = null,
    val stackName: String,
    val branch: String? = null,
    val composePath: String? = null,
    val envFilePath: String? = null,
    val buildOnDeploy: Boolean? = null,
    val repullImages: Boolean? = null,
    val forceRedeploy: Boolean? = null
) {
    companion object {
        fun validPath(value: String): Boolean {
            if (value.isEmpty() || value.trim() != value || value.contains("\\") || value.contains(":")) return false
            if (value.any { it.isISOControl() }) return false
            return value.split("/").all { it.isNotEmpty() && it != ".." && it != "." }
        }
    }
}

data class GitSourceSettings(
    val branch: String = "",
    val composePath: String = "compose.yaml",
    val envFilePath: String = "",
    val buildOnDeploy: Boolean = false,
    val repullImages: Boolean = false,
    val forceRedeploy: Boolean = false
) {
    companion object {
        fun from(source: GitSource?): GitSourceSettings = if (source == null) {
            GitSourceSettings()
        } else {
            GitSourceSettings(
                branch = source.branch.orEmpty(),
                composePath = source.composePath ?: "compose.yaml",
                envFilePath = source.envFilePath.orEmpty(),
                buildOnDeploy = source.buildOnDeploy ?: false,
                repullImages = source.repullImages ?: false,
                forceRedeploy = source.forceRedeploy ?: false
            )
        }
    }

    fun isValid(comparedTo: GitSource?): Boolean {
        val old = comparedTo?.let { from(it) }
        return (branch == old?.branch || branch.isEmpty() || GitRepository.validBranch(branch)) &&
            (composePath == old?.composePath || GitSource.validPath(composePath)) &&
            (envFilePath == old?.envFilePath || envFilePath.isEmpty() || GitSource.validPath(envFilePath))
    }
}

@Serializable
data class ContainerShellInfo(
    val path: String,
    val label: String,
    val available: Boolean
)

@Serializable
data class ContainerShellDetectionResult(
    val shells: List<String> = emptyList(),
    val defaultShell: String? = null,
    val allShells: List<ContainerShellInfo> = emptyList(),
    val error: String? = null
) {
    val hasAvailableShells: Boolean get() = shells.isNotEmpty()

    fun bestShell(preferredShell: String): String? {
        if (preferredShell in shells) return preferredShell
        val preferredName = preferredShell.substringAfterLast('/')
        shells.firstOrNull { it.substringAfterLast('/') == preferredName }?.let { return it }
        return defaultShell ?: shells.firstOrNull()
    }
}

sealed interface ContainerLogEvent {
    data object SkippedLogs : ContainerLogEvent
    data object Connected : ContainerLogEvent
    data class Log(val text: String) : ContainerLogEvent
    data class ServerError(val message: String) : ContainerLogEvent
    data object Ended : ContainerLogEvent
}

enum class ContainerAction(val rawValue: String, val completedLabel: String) {
    START("start", "started"),
    STOP("stop", "stopped"),
    RESTART("restart", "restarted"),
    PAUSE("pause", "paused"),
    UNPAUSE("unpause", "resumed")
}

enum class StackAction(val rawValue: String, val endpoint: String) {
    START("start", "start"),
    STOP("stop", "stop"),
    RESTART("restart", "restart"),
    DOWN("down", "down"),
    REDEPLOY("redeploy", "deploy")
}

data class ImagePruneDeletedEntry(
    val untagged: String? = null,
    val deleted: String? = null
)

data class ImagePruneResult(
    val imagesPruned: Int,
    val spaceReclaimed: Long?
) {
    fun summaryMessage(danglingOnly: Boolean): String {
        val kind = if (danglingOnly) "dangling" else "unused"
        val freed = spaceReclaimed?.takeIf { it >= 0L }
        return when {
            imagesPruned == 0 && (freed == null || freed == 0L) -> "No $kind images to prune"
            imagesPruned > 0 && freed != null -> {
                val noun = if (imagesPruned == 1) "image" else "images"
                "Pruned $imagesPruned $noun · ${freed.formatBytes()} freed"
            }
            imagesPruned > 0 -> {
                val noun = if (imagesPruned == 1) "image" else "images"
                "Pruned $imagesPruned $noun"
            }
            else -> "Pruned $kind images · ${freed!!.formatBytes()} freed"
        }
    }

    companion object {
        /**
         * Mirrors Dockhand's prunedImageCount(): counts tagged Untagged entries first,
         * then digest Untagged entries, then Deleted layer entries.
         */
        fun countDeleted(entries: List<ImagePruneDeletedEntry>): Int {
            val untagged = entries.mapNotNull { it.untagged?.takeIf { u -> u.isNotBlank() } }
            val byTag = untagged.count { !it.contains("@sha256:") }
            if (byTag > 0) return byTag
            if (untagged.isNotEmpty()) return untagged.size
            return entries.count { !it.deleted.isNullOrBlank() }
        }
    }
}
