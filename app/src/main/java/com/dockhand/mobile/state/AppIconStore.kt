package com.dockhand.mobile.state

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.caverock.androidsvg.PreserveAspectRatio
import com.caverock.androidsvg.SVG
import com.dockhand.mobile.data.models.SelfhstIconMatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.nio.charset.StandardCharsets

/**
 * Loads, batches, decodes (SVG / WebP / PNG), and caches Dockhand container & stack icons
 * from `/api/icons/selfhst-manifest`, `/api/icons/selfhst/batch`, and `/api/container-icons`.
 */
class AppIconStore(private val scope: CoroutineScope) {
    var matcher by mutableStateOf<SelfhstIconMatcher?>(null)
        private set

    // Decoded selfh.st icons keyed by lowercase reference (null = attempted & unavailable)
    val selfhstBitmaps = mutableStateMapOf<String, ImageBitmap?>()

    // Decoded custom uploaded icons keyed by "custom:<scopeId>:<containerName>"
    val customBitmaps = mutableStateMapOf<String, ImageBitmap?>()

    // Per-environment container icon overrides keyed by container name
    private var loadedManifestBaseUrl: String? = null
    private var isLoadingManifest = false
    private var loadedOverridesScopeKey: String? = null
    private var isLoadingOverrides = false
    var containerOverrides by mutableStateOf<Map<String, String>>(emptyMap())
        private set

    private val pendingRefs = LinkedHashSet<String>()
    private val inFlightRefs = HashSet<String>()
    private val inFlightCustomKeys = HashSet<String>()
    private var batchJob: Job? = null
    private var activeBatchBaseUrl: String? = null

    fun ensureLoaded(appModel: AppModel) {
        val baseUrl = appModel.normalizedBaseUrl ?: return
        val envId = appModel.selectedEnvironment?.id

        if (loadedManifestBaseUrl != baseUrl && !isLoadingManifest) {
            isLoadingManifest = true
            scope.launch {
                try {
                    val refs = runCatching { appModel.service(baseUrl).fetchSelfhstManifest() }
                        .getOrDefault(emptySet())
                    if (refs.isNotEmpty()) {
                        matcher = SelfhstIconMatcher(refs)
                    }
                    loadedManifestBaseUrl = baseUrl
                } finally {
                    isLoadingManifest = false
                }
            }
        }

        if (envId != null) {
            val scopeKey = "${appModel.connectionScopeId}:$envId"
            if (loadedOverridesScopeKey != scopeKey && !isLoadingOverrides) {
                isLoadingOverrides = true
                scope.launch {
                    try {
                        val overrides = runCatching {
                            appModel.service(baseUrl).fetchContainerIconOverrides(envId)
                        }.getOrDefault(emptyMap())
                        containerOverrides = overrides
                        loadedOverridesScopeKey = scopeKey
                    } finally {
                        isLoadingOverrides = false
                    }
                }
            }
        }
    }

    fun overrideFor(containerName: String): String? {
        val clean = containerName.trimStart('/')
        return containerOverrides[containerName] ?: containerOverrides[clean]
    }

    fun resolveSelfhstRef(image: String, name: String): String? {
        val override = overrideFor(name)
        if (override != null) {
            return SelfhstIconMatcher.parseSelfhstOverride(override)
        }
        return matcher?.match(image, name)
    }

    fun requestSelfhst(ref: String, appModel: AppModel) {
        val clean = ref.trim().lowercase()
        if (clean.isEmpty()) return
        if (selfhstBitmaps.containsKey(clean) || clean in inFlightRefs) return
        val baseUrl = appModel.normalizedBaseUrl ?: return

        if (activeBatchBaseUrl != baseUrl) {
            pendingRefs.clear()
            activeBatchBaseUrl = baseUrl
        }
        pendingRefs.add(clean)
        if (batchJob?.isActive == true) return

        batchJob = scope.launch {
            delay(45L)
            flushBatch(appModel, baseUrl)
        }
    }

    private suspend fun flushBatch(appModel: AppModel, baseUrl: String) {
        while (pendingRefs.isNotEmpty()) {
            val batch = pendingRefs.take(80)
            batch.forEach {
                pendingRefs.remove(it)
                inFlightRefs.add(it)
            }
            try {
                val dataUris = runCatching {
                    appModel.service(baseUrl).fetchSelfhstIconsBatch(batch)
                }.getOrDefault(emptyMap())

                val decoded = withContext(Dispatchers.Default) {
                    batch.associateWith { ref ->
                        dataUris[ref]?.let { decodeDataUri(it) }
                    }
                }
                for ((ref, bmp) in decoded) {
                    selfhstBitmaps[ref] = bmp
                }
            } finally {
                batch.forEach { inFlightRefs.remove(it) }
            }
        }
    }

    fun requestCustomContainerIcon(containerName: String, envId: Int?, appModel: AppModel): String {
        val clean = containerName.trimStart('/')
        val key = "custom:${appModel.connectionScopeId}:${envId ?: -1}:$clean"
        if (customBitmaps.containsKey(key) || key in inFlightCustomKeys) return key
        val baseUrl = appModel.normalizedBaseUrl ?: return key

        inFlightCustomKeys.add(key)
        scope.launch {
            try {
                val raw = runCatching {
                    appModel.service(baseUrl).fetchRawIconBytes("/api/container-icons/$clean", environmentId = envId)
                }.getOrNull()
                val bmp = if (raw != null) {
                    withContext(Dispatchers.Default) { decodeBytes(raw.first, raw.second) }
                } else null
                customBitmaps[key] = bmp
            } finally {
                inFlightCustomKeys.remove(key)
            }
        }
        return key
    }

    companion object {
        private const val SVG_RENDER_PX = 96

        fun decodeDataUri(dataUri: String): ImageBitmap? {
            if (!dataUri.startsWith("data:", ignoreCase = true)) return null
            val commaIdx = dataUri.indexOf(',')
            if (commaIdx <= 5) return null
            val header = dataUri.substring(5, commaIdx).lowercase()
            val payload = dataUri.substring(commaIdx + 1)
            val mime = header.substringBefore(';')
            val bytes = if (header.contains(";base64")) {
                runCatching { Base64.decode(payload, Base64.DEFAULT) }.getOrNull() ?: return null
            } else {
                payload.toByteArray(StandardCharsets.UTF_8)
            }
            return decodeBytes(mime, bytes)
        }

        fun decodeBytes(contentType: String, bytes: ByteArray): ImageBitmap? {
            if (bytes.isEmpty()) return null
            val isSvg = contentType.contains("svg", ignoreCase = true) ||
                looksLikeSvg(bytes)
            return if (isSvg) {
                decodeSvg(bytes)
            } else {
                runCatching {
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                }.getOrNull()
            }
        }

        private fun looksLikeSvg(bytes: ByteArray): Boolean {
            val head = String(bytes, 0, minOf(bytes.size, 256), StandardCharsets.UTF_8).trimStart()
            return head.startsWith("<svg", ignoreCase = true) ||
                (head.startsWith("<?xml", ignoreCase = true) && head.contains("<svg", ignoreCase = true))
        }

        private fun decodeSvg(bytes: ByteArray): ImageBitmap? = runCatching {
            val svgText = String(bytes, StandardCharsets.UTF_8)
            val svg = SVG.getFromString(svgText)
            val viewBox = svg.documentViewBox
            val docW = svg.documentWidth
            val docH = svg.documentHeight
            if (viewBox == null && docW > 0f && docH > 0f) {
                svg.setDocumentViewBox(0f, 0f, docW, docH)
            }
            svg.setDocumentWidth("100%")
            svg.setDocumentHeight("100%")
            svg.documentPreserveAspectRatio = PreserveAspectRatio.LETTERBOX

            val bmp = Bitmap.createBitmap(SVG_RENDER_PX, SVG_RENDER_PX, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            svg.renderToCanvas(canvas)
            bmp.asImageBitmap()
        }.getOrNull()
    }
}
