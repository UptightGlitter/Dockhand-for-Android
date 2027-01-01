package com.dockhand.mobile.state

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.dockhand.mobile.data.models.ContainerLogEvent
import com.dockhand.mobile.data.models.ContainerLogFormatter
import com.dockhand.mobile.data.network.DockhandServiceError
import com.dockhand.mobile.data.network.dockhandUserFacingMessage
import com.dockhand.mobile.data.network.isDockhandCancellation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class ContainerLogsStore {
    var rawLogs by mutableStateOf("")
        private set
    var formattedLogs by mutableStateOf("")
        private set
    var isLoading by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var tail by mutableIntStateOf(200)
    var follow by mutableStateOf(false)
    var streamStatus by mutableStateOf("Idle")
        private set
    var skippedLogs by mutableStateOf(false)
        private set

    private var runGeneration = 0
    private var streamHasReceivedLog = false

    suspend fun run(containerId: String, appModel: AppModel) {
        val generation = ++runGeneration
        skippedLogs = false
        val selectedTail = tail
        val shouldFollow = follow
        loadSnapshot(containerId, appModel, selectedTail, generation)
        if (shouldFollow && generation == runGeneration) {
            stream(containerId, appModel, selectedTail, generation)
        }
    }

    fun cancelCurrentRun() {
        runGeneration++
        isLoading = false
        streamStatus = "Stopped"
    }

    private suspend fun loadSnapshot(
        containerId: String,
        appModel: AppModel,
        tail: Int,
        generation: Int
    ) {
        val baseUrl = appModel.normalizedBaseUrl
        val envId = appModel.selectedEnvironment?.id
        if (baseUrl == null || envId == null) {
            if (generation == runGeneration) {
                replaceLogs("")
                isLoading = false
            }
            return
        }
        isLoading = true
        error = null
        streamStatus = "Loading"
        try {
            val logs = appModel.service(baseUrl).fetchContainerLogs(containerId, envId, tail)
            if (generation != runGeneration) return
            replaceLogs(logs)
            streamStatus = "Snapshot"
        } catch (e: Throwable) {
            if (generation != runGeneration) return
            if (e.isDockhandCancellation) {
                streamStatus = "Stopped"
            } else {
                error = e.dockhandUserFacingMessage
                streamStatus = "Error"
            }
        } finally {
            if (generation == runGeneration) isLoading = false
        }
    }

    private suspend fun stream(
        containerId: String,
        appModel: AppModel,
        tail: Int,
        generation: Int
    ) {
        val baseUrl = appModel.normalizedBaseUrl ?: return
        val envId = appModel.selectedEnvironment?.id ?: return
        isLoading = true
        error = null
        streamHasReceivedLog = false
        streamStatus = "Connecting"
        try {
            appModel.service(baseUrl).streamContainerLogs(containerId, envId, tail) { event ->
                withContext(Dispatchers.Main) {
                    if (generation != runGeneration) return@withContext
                    when (event) {
                        ContainerLogEvent.SkippedLogs -> skippedLogs = true
                        ContainerLogEvent.Connected -> {
                            isLoading = false
                            streamStatus = "Live"
                        }
                        is ContainerLogEvent.Log -> {
                            if (!streamHasReceivedLog) {
                                replaceLogs("")
                                streamHasReceivedLog = true
                            }
                            appendLiveLog(event.text)
                            isLoading = false
                            streamStatus = "Live"
                        }
                        is ContainerLogEvent.ServerError -> {
                            error = DockhandServiceError.LogsUnavailable(event.message).dockhandUserFacingMessage
                            isLoading = false
                            streamStatus = "Error"
                        }
                        ContainerLogEvent.Ended -> {
                            isLoading = false
                            streamStatus = "Stopped"
                        }
                    }
                }
            }
            if (generation == runGeneration && error == null) {
                streamStatus = "Stopped"
            }
        } catch (e: Throwable) {
            if (generation != runGeneration) return
            if (e.isDockhandCancellation) {
                streamStatus = "Stopped"
            } else {
                error = e.dockhandUserFacingMessage
                streamStatus = "Error"
            }
        } finally {
            if (generation == runGeneration) isLoading = false
        }
    }

    private fun replaceLogs(logs: String) {
        rawLogs = logs
        formattedLogs = ContainerLogFormatter.orderedLatestFirst(logs)
    }

    private fun appendLiveLog(chunk: String) {
        if (chunk.isEmpty()) return
        val combined = buildString {
            append(rawLogs)
            if (rawLogs.isNotEmpty() && !rawLogs.endsWith("\n") && !chunk.startsWith("\n")) {
                append('\n')
            }
            append(chunk)
        }
        val maxChars = 200_000
        rawLogs = if (combined.length > maxChars) {
            skippedLogs = true
            combined.takeLast(maxChars)
        } else {
            combined
        }
        formattedLogs = ContainerLogFormatter.orderedLatestFirst(rawLogs)
    }
}
