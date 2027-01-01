package com.dockhand.mobile.state

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.dockhand.mobile.data.models.*
import com.dockhand.mobile.data.network.DockhandService
import com.dockhand.mobile.data.network.DockhandServiceError
import com.dockhand.mobile.data.network.dockhandUserFacingMessage
import com.dockhand.mobile.data.network.isDockhandCancellation
import kotlinx.coroutines.delay
import java.util.UUID

enum class ImagePullStatus { IDLE, PULLING, COMPLETE, FAILED, CANCELLED }

data class ImagePullLayer(
    val id: String,
    val status: String,
    val progress: String? = null,
    val current: Long? = null,
    val total: Long? = null,
    val isComplete: Boolean = false
) {
    val percentage: Float?
        get() = if (current != null && total != null && total > 0) {
            (current.toFloat() / total.toFloat()).coerceIn(0f, 1f)
        } else null

    val isAlreadyPresent: Boolean
        get() = status.equals("Already exists", ignoreCase = true)
}

sealed interface ImageActionScope {
    data object ListScope : ImageActionScope
    data class ImageScope(val imageId: String) : ImageActionScope
}

class ImagesStore {
    var images by mutableStateOf<List<ImageSummary>>(emptyList())
        private set
    var isLoading by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
    var actionMessage by mutableStateOf<String?>(null)
    var actionMessageScope by mutableStateOf<ImageActionScope?>(null)
    var activeActionId by mutableStateOf<String?>(null)
        private set
    var pullStatus by mutableStateOf(ImagePullStatus.IDLE)
        private set
    var pullLayers by mutableStateOf<List<ImagePullLayer>>(emptyList())
        private set
    var pullOutput by mutableStateOf<List<String>>(emptyList())
        private set
    var pullStatusMessage by mutableStateOf<String?>(null)
        private set
    var pullError by mutableStateOf<String?>(null)
        private set

    private var listLoadToken = UUID.randomUUID().toString()
    private var loadedListScopeId: String? = null
    private val layerIdRegex = Regex("^[a-fA-F0-9]{12}$")

    val pullProgress: Float
        get() = if (pullLayers.isEmpty()) 0f else pullLayers.count { it.isComplete }.toFloat() / pullLayers.size.toFloat()

    val pullDownloadedBytes: Long
        get() = pullLayers.sumOf { (it.current ?: 0L).coerceAtLeast(0L) }

    val pullTotalBytes: Long
        get() = pullLayers.sumOf { (it.total ?: 0L).coerceAtLeast(0L) }

    val isPulledImageUpToDate: Boolean
        get() = pullLayers.isNotEmpty() && pullLayers.all { it.isAlreadyPresent }

    suspend fun load(appModel: AppModel) {
        val scope = appModel.connectionLoadId
        val token = UUID.randomUUID().toString()
        listLoadToken = token
        if (loadedListScopeId != scope) {
            images = emptyList()
            loadedListScopeId = scope
        }
        error = null
        val baseUrl = appModel.normalizedBaseUrl
        val envId = appModel.selectedEnvironment?.id
        if (baseUrl == null || envId == null) {
            images = emptyList()
            isLoading = false
            return
        }
        isLoading = true
        try {
            val loaded = appModel.service(baseUrl).fetchImages(envId)
            if (listLoadToken != token || scope != appModel.connectionLoadId) return
            images = loaded.sortedBy { it.displayName.lowercase() }
        } catch (e: Throwable) {
            if (listLoadToken == token && scope == appModel.connectionLoadId && !e.isDockhandCancellation) {
                error = e.dockhandUserFacingMessage
            }
        } finally {
            if (listLoadToken == token) isLoading = false
        }
    }

    suspend fun pullImage(name: String, scope: ImageActionScope = ImageActionScope.ListScope, appModel: AppModel) {
        val baseUrl = appModel.normalizedBaseUrl ?: return
        val envId = appModel.selectedEnvironment?.id ?: return
        resetPullProgress()
        activeActionId = "pull"
        pullStatus = ImagePullStatus.PULLING
        actionMessage = null
        actionMessageScope = null
        error = null
        try {
            val svc = appModel.service(baseUrl)
            pullOutput = listOf("Starting pull for $name")
            when (val res = svc.startImagePull(name, envId)) {
                is ImagePullStartResult.Completed -> applyPullEvent(res.event)
                is ImagePullStartResult.Job -> watchPullJob(res.jobId, svc)
            }
            pullStatus = ImagePullStatus.COMPLETE
            val msg = if (isPulledImageUpToDate) "Image is already up to date" else "Pull completed"
            pullOutput = pullOutput + msg
            actionMessage = msg
            actionMessageScope = scope
            appModel.requestDashboardRefresh()
            load(appModel)
        } catch (e: Throwable) {
            if (e.isDockhandCancellation) {
                pullStatus = ImagePullStatus.CANCELLED
                pullOutput = pullOutput + "Progress monitoring cancelled"
            } else {
                pullStatus = ImagePullStatus.FAILED
                pullError = e.dockhandUserFacingMessage
                pullOutput = pullOutput + "Error: ${pullError.orEmpty()}"
            }
        } finally {
            activeActionId = null
        }
    }

    fun resetPullProgress() {
        pullStatus = ImagePullStatus.IDLE
        pullLayers = emptyList()
        pullOutput = emptyList()
        pullStatusMessage = null
        pullError = null
    }

    private suspend fun watchPullJob(jobId: String, service: DockhandService) {
        var cursor = 0
        while (true) {
            val snap = service.fetchImagePullJob(jobId)
            if (cursor < snap.lines.size) {
                for (i in cursor until snap.lines.size) {
                    val line = snap.lines[i]
                    if (line.event != "result") applyPullEvent(line.data)
                }
                cursor = snap.lines.size
            }
            if (snap.status != "running") {
                if (snap.status == "error") {
                    throw DockhandServiceError.Message(snap.result?.error ?: "Image pull failed")
                }
                if (!snap.result?.error.isNullOrBlank()) {
                    throw DockhandServiceError.Message(snap.result!!.error!!)
                }
                return
            }
            delay(500)
        }
    }

    private fun applyPullEvent(event: ImagePullProgressEvent) {
        if (event.status == "error") {
            pullError = event.error ?: "Image pull failed"
            return
        }
        if (event.status == "complete") return
        val id = event.id
        if (id != null && layerIdRegex.matches(id)) {
            val normStatus = event.status ?: "Processing"
            val done = normStatus.equals("pull complete", ignoreCase = true) ||
                normStatus.equals("already exists", ignoreCase = true)
            val list = pullLayers.toMutableList()
            val idx = list.indexOfFirst { it.id == id }
            if (idx >= 0) {
                val old = list[idx]
                list[idx] = old.copy(
                    status = normStatus,
                    progress = event.progress ?: old.progress,
                    current = event.progressDetail?.current ?: old.current,
                    total = event.progressDetail?.total ?: old.total,
                    isComplete = old.isComplete || done
                )
                if (done && !old.isComplete) pullOutput = pullOutput + "$id: $normStatus"
            } else {
                list.add(
                    ImagePullLayer(
                        id = id,
                        status = normStatus,
                        progress = event.progress,
                        current = event.progressDetail?.current,
                        total = event.progressDetail?.total,
                        isComplete = done
                    )
                )
                if (done) pullOutput = pullOutput + "$id: $normStatus"
            }
            pullLayers = list
            return
        }
        val st = event.status?.takeIf { it.isNotEmpty() } ?: return
        val line = if (id != null) "$id: $st" else st
        pullStatusMessage = line
        pullOutput = pullOutput + line
    }

    suspend fun pruneImages(danglingOnly: Boolean, appModel: AppModel) {
        val baseUrl = appModel.normalizedBaseUrl ?: return
        val envId = appModel.selectedEnvironment?.id ?: return
        activeActionId = if (danglingOnly) "prune" else "prune-unused"
        actionMessage = null
        actionMessageScope = null
        error = null
        try {
            appModel.service(baseUrl).pruneImages(envId, danglingOnly)
            actionMessage = if (danglingOnly) "Dangling images pruned" else "Unused images pruned"
            actionMessageScope = ImageActionScope.ListScope
            appModel.requestDashboardRefresh()
            load(appModel)
        } catch (e: Throwable) {
            if (!e.isDockhandCancellation) error = e.dockhandUserFacingMessage
        } finally {
            activeActionId = null
        }
    }

    suspend fun tagImage(image: ImageSummary, repo: String, tag: String, appModel: AppModel) {
        val baseUrl = appModel.normalizedBaseUrl ?: return
        val envId = appModel.selectedEnvironment?.id ?: return
        activeActionId = "tag:${image.id}"
        actionMessage = null
        error = null
        try {
            appModel.service(baseUrl).tagImage(image.id, envId, repo, tag)
            actionMessage = "$repo:$tag created"
            actionMessageScope = ImageActionScope.ImageScope(image.id)
            load(appModel)
        } catch (e: Throwable) {
            if (!e.isDockhandCancellation) error = e.dockhandUserFacingMessage
        } finally {
            activeActionId = null
        }
    }

    suspend fun deleteImage(reference: String, appModel: AppModel): Boolean {
        val baseUrl = appModel.normalizedBaseUrl ?: return false
        val envId = appModel.selectedEnvironment?.id ?: return false
        activeActionId = "delete:$reference"
        actionMessage = null
        error = null
        return try {
            appModel.service(baseUrl).deleteImage(reference, envId)
            actionMessage = "$reference deleted"
            actionMessageScope = ImageActionScope.ListScope
            appModel.requestDashboardRefresh()
            load(appModel)
            true
        } catch (e: Throwable) {
            if (!e.isDockhandCancellation) error = e.dockhandUserFacingMessage
            false
        } finally {
            activeActionId = null
        }
    }

    suspend fun deleteImageTag(tag: String, imageId: String, appModel: AppModel) {
        val baseUrl = appModel.normalizedBaseUrl ?: return
        val envId = appModel.selectedEnvironment?.id ?: return
        activeActionId = "delete-tag:$tag"
        actionMessage = null
        error = null
        try {
            appModel.service(baseUrl).deleteImageTag(tag, envId)
            actionMessage = "$tag removed"
            actionMessageScope = ImageActionScope.ImageScope(imageId)
            load(appModel)
        } catch (e: Throwable) {
            if (!e.isDockhandCancellation) error = e.dockhandUserFacingMessage
        } finally {
            activeActionId = null
        }
    }

    suspend fun scanImage(image: ImageSummary, appModel: AppModel): ImageScanDocument {
        val baseUrl = appModel.normalizedBaseUrl ?: throw DockhandServiceError.InvalidResponse
        val envId = appModel.selectedEnvironment?.id ?: throw DockhandServiceError.InvalidResponse
        activeActionId = "scan:${image.id}"
        error = null
        return try {
            appModel.service(baseUrl).scanImage(image.displayName, envId)
        } finally {
            activeActionId = null
        }
    }

    fun image(id: String): ImageSummary? = images.firstOrNull { it.id == id }

    val listActionMessage: String?
        get() = if (actionMessageScope == ImageActionScope.ListScope) actionMessage else null

    fun actionMessageFor(imageId: String): String? =
        if (actionMessageScope == ImageActionScope.ImageScope(imageId)) actionMessage else null

    fun isRunning(action: String, reference: String): Boolean = activeActionId == "$action:$reference"
}
