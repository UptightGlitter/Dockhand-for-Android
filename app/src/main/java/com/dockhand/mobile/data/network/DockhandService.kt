package com.dockhand.mobile.data.network

import com.dockhand.mobile.data.models.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

object DockhandHttpClient {
    val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    val mediaTypeJson = "application/json; charset=utf-8".toMediaType()

    val shared: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .cookieJar(CookieJar.NO_COOKIES)
        .cache(null)
        .build()

    val streaming: OkHttpClient = shared.newBuilder()
        .readTimeout(0, TimeUnit.SECONDS)
        .build()

    val publicClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .cookieJar(CookieJar.NO_COOKIES)
        .build()
}

class DockhandService(
    val baseUrl: String,
    token: String = "",
    customHeaders: List<DockhandCustomHeader> = emptyList(),
    private val client: OkHttpClient = DockhandHttpClient.shared,
    private val streamingClient: OkHttpClient = DockhandHttpClient.streaming
) {
    val token: String = DockhandToken.normalized(token)
    val customHeaders: List<DockhandCustomHeader> = DockhandCustomHeaderValidator.sanitized(customHeaders)
    private val json = DockhandHttpClient.json

    private fun buildUrl(
        path: String,
        environmentId: Int? = null,
        extraQuery: List<Pair<String, String>> = emptyList()
    ): HttpUrl {
        val base = baseUrl.trimEnd('/').toHttpUrlOrNull() ?: throw DockhandServiceError.InvalidResponse
        val builder = base.newBuilder()
        val cleanPath = path.trimStart('/')
        for (segment in cleanPath.split('/').filter { it.isNotEmpty() }) {
            builder.addPathSegment(segment)
        }
        if (environmentId != null) {
            builder.addQueryParameter("env", environmentId.toString())
        }
        for ((k, v) in extraQuery) {
            builder.addQueryParameter(k, v)
        }
        return builder.build()
    }

    private fun Request.Builder.authorize(): Request.Builder {
        if (token.isNotEmpty()) {
            header("Authorization", "Bearer $token")
        }
        for (h in customHeaders) {
            if (h.name.isNotEmpty() && h.value.isNotEmpty()) {
                addHeader(h.name, h.value)
            }
        }
        return this
    }

    private suspend fun execute(request: Request, httpClient: OkHttpClient = client): Pair<Int, String> {
        var currentRequest = request
        var redirects = 0
        while (true) {
            val response = executeCall(httpClient.newCall(currentRequest))
            var nextRequest: Request? = null
            var result: Pair<Int, String>? = null
            response.use { res ->
                if (res.code in 300..399) {
                    val loc = res.header("Location")
                    val resolved = loc?.let { currentRequest.url.resolve(it) }
                    if (resolved != null && DockhandRedirectPolicy.allows(currentRequest.url, resolved) && redirects < 5) {
                        redirects++
                        nextRequest = currentRequest.newBuilder().url(resolved).build()
                    } else {
                        throw DockhandProxyChallenge.detect(res) ?: DockhandServiceError.UnexpectedStatus(res.code)
                    }
                } else {
                    DockhandProxyChallenge.detect(res)?.let { throw it }
                    val bodyStr = withContext(Dispatchers.IO) { res.body?.string().orEmpty() }
                    result = res.code to bodyStr
                }
            }
            if (nextRequest != null) {
                currentRequest = nextRequest!!
                continue
            }
            return result ?: throw DockhandServiceError.InvalidResponse
        }
    }

    private suspend fun executeCall(call: Call): Response = suspendCancellableCoroutine { cont ->
        cont.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (cont.isActive) cont.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                if (cont.isActive) {
                    cont.resume(response)
                } else {
                    response.close()
                }
            }
        })
    }

    private fun validateStatus(code: Int, body: String) {
        if (code in 200..299) return
        val errMsg = runCatching {
            json.parseToJsonElement(body).jsonObject["error"]?.jsonPrimitive?.contentOrNull
        }.getOrNull()
        if (!errMsg.isNullOrBlank()) {
            throw DockhandServiceError.Message(errMsg)
        }
        throw DockhandServiceError.UnexpectedStatus(code)
    }

    private suspend fun requestJsonText(
        path: String,
        method: String = "GET",
        environmentId: Int? = null,
        extraQuery: List<Pair<String, String>> = emptyList(),
        bodyJson: String? = null,
        accept: String = "application/json"
    ): Pair<Int, String> {
        val url = buildUrl(path, environmentId, extraQuery)
        val reqBody = when {
            bodyJson != null -> bodyJson.toRequestBody(DockhandHttpClient.mediaTypeJson)
            method in setOf("POST", "PUT", "PATCH") -> "".toRequestBody(null)
            else -> null
        }
        val req = Request.Builder()
            .url(url)
            .method(method, reqBody)
            .header("Accept", accept)
            .apply { if (bodyJson != null) header("Content-Type", "application/json") }
            .authorize()
            .build()
        return execute(req)
    }

    // MARK: - Health & Environments

    suspend fun fetchHealthStatus(): String {
        val (code, body) = requestJsonText("/api/health")
        validateStatus(code, body)
        val obj = json.parseToJsonElement(body).jsonObject
        return obj["status"]?.jsonPrimitive?.contentOrNull ?: throw DockhandServiceError.InvalidResponse
    }

    suspend fun fetchEnvironments(): List<DockhandEnvironment> {
        val (code, body) = requestJsonText("/api/environments")
        validateStatus(code, body)
        val arr = json.parseToJsonElement(body).jsonArray
        return arr.map { elem ->
            val o = elem.jsonObject
            DockhandEnvironment(
                id = o.intVal("id") ?: throw DockhandServiceError.InvalidResponse,
                name = o.strVal("name") ?: throw DockhandServiceError.InvalidResponse,
                host = o.strVal("host"),
                port = o.intVal("port") ?: 0,
                protocol = o.strVal("protocol") ?: "http",
                icon = o.strVal("icon") ?: "globe",
                collectActivity = o.boolVal("collectActivity") ?: false,
                collectMetrics = o.boolVal("collectMetrics") ?: false,
                highlightChanges = o.boolVal("highlightChanges") ?: false,
                connectionType = o.strVal("connectionType") ?: "socket",
                socketPath = o.strVal("socketPath") ?: "",
                publicIp = o.strVal("publicIp"),
                timezone = o.strVal("timezone"),
                updateCheckEnabled = o.boolVal("updateCheckEnabled"),
                updateCheckAutoUpdate = o.boolVal("updateCheckAutoUpdate"),
                imagePruneEnabled = o.boolVal("imagePruneEnabled"),
                createdAt = o.strVal("createdAt") ?: "",
                updatedAt = o.strVal("updatedAt")
            )
        }
    }

    // MARK: - Dashboard & System

    suspend fun fetchDashboardStats(environmentId: Int): DashboardEnvironmentSnapshot {
        val (code, body) = requestJsonText("/api/dashboard/stats", environmentId = environmentId)
        validateStatus(code, body)
        val o = json.parseToJsonElement(body).jsonObject
        val id = o.intVal("id") ?: throw DockhandServiceError.InvalidResponse
        val name = o.strVal("name") ?: throw DockhandServiceError.InvalidResponse
        val c = o.objVal("containers")
        val img = o.objVal("images")
        val vol = o.objVal("volumes")
        val net = o.objVal("networks")
        val st = o.objVal("stacks")
        val met = o.objVal("metrics")
        val ev = o.objVal("events")
        return DashboardEnvironmentSnapshot(
            id = id,
            name = name,
            port = o.intVal("port") ?: 0,
            icon = o.strVal("icon") ?: "globe",
            socketPath = o.strVal("socketPath") ?: "",
            collectActivity = o.boolVal("collectActivity") ?: false,
            collectMetrics = o.boolVal("collectMetrics") ?: false,
            scannerEnabled = o.boolVal("scannerEnabled") ?: false,
            updateCheckEnabled = o.boolVal("updateCheckEnabled") ?: false,
            updateCheckAutoUpdate = o.boolVal("updateCheckAutoUpdate") ?: false,
            connectionType = o.strVal("connectionType") ?: "unknown",
            online = o.boolVal("online") ?: false,
            containers = DashboardEnvironmentSnapshot.Containers(
                total = c?.intVal("total") ?: 0,
                running = c?.intVal("running") ?: 0,
                stopped = c?.intVal("stopped") ?: 0,
                paused = c?.intVal("paused") ?: 0,
                restarting = c?.intVal("restarting") ?: 0,
                unhealthy = c?.intVal("unhealthy") ?: 0,
                pendingUpdates = c?.intVal("pendingUpdates") ?: 0
            ),
            images = DashboardEnvironmentSnapshot.Images(
                total = img?.intVal("total") ?: 0,
                totalSize = img?.longVal("totalSize") ?: 0L
            ),
            volumes = DashboardEnvironmentSnapshot.Volumes(
                total = vol?.intVal("total") ?: 0,
                totalSize = vol?.longVal("totalSize") ?: 0L
            ),
            containersSize = o.longVal("containersSize") ?: 0L,
            buildCacheSize = o.longVal("buildCacheSize") ?: 0L,
            networks = DashboardEnvironmentSnapshot.Networks(total = net?.intVal("total") ?: 0),
            stacks = DashboardEnvironmentSnapshot.Stacks(
                total = st?.intVal("total") ?: 0,
                running = st?.intVal("running") ?: 0,
                partial = st?.intVal("partial") ?: 0,
                stopped = st?.intVal("stopped") ?: 0
            ),
            metrics = DashboardEnvironmentSnapshot.Metrics(
                cpuPercent = met?.doubleVal("cpuPercent") ?: 0.0,
                memoryPercent = met?.doubleVal("memoryPercent") ?: 0.0,
                memoryUsed = met?.longVal("memoryUsed") ?: 0L,
                memoryTotal = met?.longVal("memoryTotal") ?: 0L
            ),
            events = DashboardEnvironmentSnapshot.Events(
                total = ev?.intVal("total") ?: 0,
                today = ev?.intVal("today") ?: 0
            )
        )
    }

    suspend fun fetchDashboardHost(environmentId: Int): DashboardHostSnapshot {
        val (code, body) = requestJsonText("/api/system", environmentId = environmentId)
        validateStatus(code, body)
        val o = json.parseToJsonElement(body).jsonObject
        val dockerObj = o.objVal("docker") ?: throw DockhandServiceError.InvalidResponse
        val hostObj = o.objVal("host") ?: throw DockhandServiceError.InvalidResponse
        val connObj = dockerObj.objVal("connection")
        val dockhandObj = o.objVal("dockhand") ?: o.objVal("app") ?: o.objVal("server")
        val runtime = o.objVal("runtime")
        val labels = runtime?.objVal("ownContainer")?.objVal("labels")
        val legacyVersion = dockhandObj?.strVal("version") ?: o.strVal("dockhandVersion") ?: o.strVal("version")
        val legacyCommit = dockhandObj?.strVal("commit") ?: dockhandObj?.strVal("gitCommit") ?: o.strVal("commit")

        return DashboardHostSnapshot(
            dockhand = DashboardHostSnapshot.Dockhand(
                version = labels?.strVal("version") ?: legacyVersion,
                build = dockhandObj?.strVal("build") ?: o.strVal("build"),
                commit = labels?.strVal("revision") ?: legacyCommit,
                runtime = dockhandObj?.strVal("runtime") ?: runtime?.strVal("runtimeName"),
                database = dockhandObj?.strVal("database") ?: o.strVal("database")
            ),
            docker = DashboardHostSnapshot.Docker(
                version = dockerObj.strVal("version") ?: "Unknown",
                apiVersion = dockerObj.strVal("apiVersion") ?: "Unknown",
                os = dockerObj.strVal("os") ?: "Unknown",
                arch = dockerObj.strVal("arch") ?: "Unknown",
                kernelVersion = dockerObj.strVal("kernelVersion") ?: "Unknown",
                serverVersion = dockerObj.strVal("serverVersion") ?: "Unknown",
                connectionType = connObj?.strVal("type") ?: "unknown",
                socketPath = connObj?.strVal("socketPath")
            ),
            host = DashboardHostSnapshot.Host(
                name = hostObj.strVal("name") ?: "Unknown",
                cpus = hostObj.intVal("cpus") ?: 0,
                memory = hostObj.longVal("memory") ?: 0L,
                storageDriver = hostObj.strVal("storageDriver") ?: "Unknown"
            )
        )
    }

    suspend fun fetchDockhandChangelog(environmentId: Int, serverVersion: String?): List<DockhandChangelogRelease> {
        if (serverVersion != null && !DockhandChangelogRelease.supportsChangelog(serverVersion)) {
            throw DockhandServiceError.InvalidResponse
        }
        val (code, body) = requestJsonText("/api/changelog", environmentId = environmentId)
        validateStatus(code, body)
        val arr = json.parseToJsonElement(body).jsonArray
        return arr.mapNotNull { el ->
            val obj = el.jsonObject
            if (obj.boolVal("comingSoon") == true) return@mapNotNull null
            val version = obj.strVal("version") ?: return@mapNotNull null
            val changes = obj["changes"]?.jsonArray?.mapNotNull { ch ->
                when (ch) {
                    is JsonPrimitive -> DockhandChangelogRelease.Change(null, ch.content)
                    is JsonObject -> ch.strVal("text")?.let { DockhandChangelogRelease.Change(ch.strVal("type"), it) }
                    else -> null
                }
            } ?: emptyList()
            DockhandChangelogRelease(version = version, date = obj.strVal("date"), changes = changes)
        }
    }

    suspend fun fetchVolumes(environmentId: Int): List<VolumeSnapshot> {
        val (code, body) = requestJsonText("/api/volumes", environmentId = environmentId)
        validateStatus(code, body)
        return json.parseToJsonElement(body).jsonArray.mapNotNull { el ->
            val o = el.jsonObject
            val name = o.strVal("name") ?: return@mapNotNull null
            val usedBy = o["usedBy"]?.jsonArray?.mapNotNull { u ->
                val uo = u.jsonObject
                val cid = uo.strVal("containerId") ?: return@mapNotNull null
                val cname = uo.strVal("containerName") ?: return@mapNotNull null
                VolumeUsageSnapshot(cid, cname)
            } ?: emptyList()
            VolumeSnapshot(
                name = name,
                driver = o.strVal("driver") ?: "Unknown",
                scope = o.strVal("scope") ?: "Unknown",
                usedBy = usedBy
            )
        }
    }

    suspend fun fetchNetworks(environmentId: Int): List<NetworkSnapshot> {
        val (code, body) = requestJsonText("/api/networks", environmentId = environmentId)
        validateStatus(code, body)
        return json.parseToJsonElement(body).jsonArray.mapNotNull { el ->
            val o = el.jsonObject
            val id = o.strVal("id") ?: return@mapNotNull null
            val name = o.strVal("name") ?: return@mapNotNull null
            val containers = o.objVal("containers")?.entries?.map { (cid, v) ->
                val co = v.jsonObject
                NetworkUsageSnapshot(
                    containerId = cid,
                    containerName = co.strVal("name") ?: "Unknown container",
                    ipv4Address = co.strVal("ipv4Address") ?: ""
                )
            }?.sortedBy { it.containerName.lowercase() } ?: emptyList()
            val subnets = o.objVal("ipam")?.get("config")?.jsonArray?.mapNotNull {
                it.jsonObject.strVal("subnet")
            } ?: emptyList()
            NetworkSnapshot(
                id = id,
                name = name,
                driver = o.strVal("driver") ?: "Unknown",
                scope = o.strVal("scope") ?: "Unknown",
                isInternal = o.boolVal("internal") ?: false,
                subnets = subnets,
                containers = containers
            )
        }
    }

    suspend fun fetchContainerActivity(environmentId: Int, limit: Int = 100): ContainerActivitySnapshot {
        val (code, body) = requestJsonText(
            "/api/activity",
            environmentId = environmentId,
            extraQuery = listOf("environmentId" to environmentId.toString(), "limit" to limit.toString())
        )
        validateStatus(code, body)
        val o = json.parseToJsonElement(body).jsonObject
        val events = o["events"]?.jsonArray?.mapNotNull { el ->
            val eo = el.jsonObject
            val id = eo.intVal("id") ?: return@mapNotNull null
            val cid = eo.strVal("containerId") ?: return@mapNotNull null
            val action = eo.strVal("action") ?: return@mapNotNull null
            val ts = eo.strVal("timestamp") ?: return@mapNotNull null
            ContainerEventSnapshot(
                id = id,
                containerId = cid,
                containerName = eo.strVal("containerName"),
                image = eo.strVal("image"),
                action = action,
                timestamp = ts
            )
        } ?: emptyList()
        return ContainerActivitySnapshot(events = events, total = o.intVal("total") ?: events.size)
    }

    // MARK: - Containers & Updates

    suspend fun fetchContainers(environmentId: Int): List<DockhandContainer> {
        val (code, body) = requestJsonText("/api/containers", environmentId = environmentId)
        validateStatus(code, body)
        return json.decodeFromString(body)
    }

    suspend fun containerAction(action: ContainerAction, containerId: String, environmentId: Int) {
        val (code, body) = requestJsonText(
            "/api/containers/$containerId/${action.rawValue}",
            method = "POST",
            environmentId = environmentId
        )
        validateStatus(code, body)
        val obj = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
        if (obj?.boolVal("success") == false) {
            throw DockhandServiceError.Message(obj.strVal("error") ?: "Action failed")
        }
    }

    suspend fun fetchPendingContainerUpdates(environmentId: Int): List<PendingContainerUpdate> {
        val (code, body) = requestJsonText("/api/containers/pending-updates", environmentId = environmentId)
        validateStatus(code, body)
        val o = json.parseToJsonElement(body).jsonObject
        return o["pendingUpdates"]?.jsonArray?.mapNotNull { el ->
            val u = el.jsonObject
            val cid = u.strVal("containerId") ?: return@mapNotNull null
            val cname = u.strVal("containerName") ?: return@mapNotNull null
            val newer = u.objVal("newerVersion")
            val tags = newer?.get("skipped")?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull }?.toMutableList()
                ?: mutableListOf()
            val targetTag = newer?.strVal("tag")
            if (targetTag != null && tags.lastOrNull() != targetTag) tags.add(targetTag)
            PendingContainerUpdate(
                containerId = cid,
                containerName = cname,
                currentImage = u.strVal("currentImage") ?: "Unknown image",
                checkedAt = u.strVal("checkedAt"),
                newerTags = tags,
                hasImageUpdate = u.boolVal("hasImageUpdate") ?: true,
                pinnedToDigest = u.boolVal("pinnedToDigest") ?: false
            )
        } ?: emptyList()
    }

    suspend fun fetchContainerReleaseNotes(
        update: PendingContainerUpdate,
        environmentId: Int,
        serverVersion: String?
    ): ContainerReleaseNotes {
        if (!DockhandChangelogRelease.supportsContainerNotes(serverVersion)) {
            throw DockhandServiceError.InvalidResponse
        }
        suspend fun fetchFor(identifier: String): ContainerReleaseNotes {
            val (code, body) = requestJsonText(
                "/api/containers/$identifier/version-notes",
                environmentId = environmentId,
                extraQuery = listOf("versions" to update.newerTags.joinToString(","))
            )
            validateStatus(code, body)
            return json.decodeFromString(body)
        }
        return try {
            fetchFor(update.containerId)
        } catch (e: DockhandServiceError) {
            val canRetryByName = (e is DockhandServiceError.UnexpectedStatus && (e.code == 404 || e.code == 500)) ||
                (e is DockhandServiceError.Message && e.detail == "Failed to resolve release notes")
            if (canRetryByName && update.containerName != update.containerId && update.containerName.matches(Regex("^[a-zA-Z0-9_.-]+$"))) {
                fetchFor(update.containerName)
            } else {
                throw e
            }
        }
    }

    suspend fun startContainerUpdateCheck(environmentId: Int): ContainerUpdateCheckOperation {
        val (code, body) = requestJsonText(
            "/api/containers/check-updates",
            method = "POST",
            environmentId = environmentId
        )
        validateStatus(code, body)
        val obj = json.parseToJsonElement(body).jsonObject
        val jobId = obj.strVal("jobId")
        if (!jobId.isNullOrBlank()) return ContainerUpdateCheckOperation.Job(jobId)
        return ContainerUpdateCheckOperation.Completed(json.decodeFromString(body))
    }

    suspend fun fetchContainerUpdateCheckJob(jobId: String): ContainerUpdateCheckJobSnapshot {
        val (code, body) = requestJsonText("/api/jobs/$jobId")
        validateStatus(code, body)
        return json.decodeFromString(body)
    }

    suspend fun updateContainers(ids: List<String>, environmentId: Int): ContainerBatchUpdateResponse {
        val payload = buildJsonObject {
            putJsonArray("containerIds") { ids.forEach { add(it) } }
        }.toString()
        val (code, body) = requestJsonText(
            "/api/containers/batch-update",
            method = "POST",
            environmentId = environmentId,
            bodyJson = payload
        )
        validateStatus(code, body)
        return json.decodeFromString(body)
    }

    suspend fun updateContainersWithProgress(
        ids: List<String>,
        environmentId: Int,
        onProgress: suspend (ContainerBatchUpdateProgress) -> Unit
    ): ContainerBatchUpdateResponse {
        val payload = buildJsonObject {
            putJsonArray("containerIds") { ids.forEach { add(it) } }
        }.toString()
        val (code, body) = requestJsonText(
            "/api/containers/batch-update-stream",
            method = "POST",
            environmentId = environmentId,
            bodyJson = payload
        )
        if (code == 404 || code == 405) {
            onProgress(ContainerBatchUpdateProgress(type = "start", message = "Pulling images and recreating containers…"))
            return updateContainers(ids, environmentId)
        }
        validateStatus(code, body)
        val jobId = json.parseToJsonElement(body).jsonObject.strVal("jobId")
            ?: throw DockhandServiceError.InvalidResponse

        var cursor = 0
        val results = mutableMapOf<String, ContainerBatchUpdateResult>()
        while (true) {
            coroutineContext.ensureActive()
            onProgress(ContainerBatchUpdateProgress(type = "heartbeat"))
            val (jCode, jBody) = requestJsonText("/api/jobs/$jobId")
            validateStatus(jCode, jBody)
            val jobObj = json.parseToJsonElement(jBody).jsonObject
            val status = jobObj.strVal("status") ?: "running"
            val lines = jobObj["lines"]?.jsonArray ?: JsonArray(emptyList())
            if (cursor < lines.size) {
                for (i in cursor until lines.size) {
                    val dataEl = lines[i].jsonObject["data"] ?: continue
                    val ev = runCatching { json.decodeFromJsonElement<ContainerBatchUpdateProgress>(dataEl) }.getOrNull()
                        ?: continue
                    if (ev.isTerminalContainerStep && ev.containerId != null && ev.containerId in ids) {
                        results[ev.containerId] = ContainerBatchUpdateResult(
                            containerId = ev.containerId,
                            containerName = ev.containerName ?: ev.containerId,
                            success = ev.step == "done",
                            error = ev.error ?: ev.message
                        )
                    }
                    onProgress(ev)
                }
                cursor = lines.size
            }
            if (status != "running") {
                val resObj = jobObj.objVal("result")
                val sumObj = resObj?.objVal("summary")
                if (status == "error" || resObj?.strVal("type") != "complete" || sumObj == null) {
                    throw DockhandServiceError.Message(
                        resObj?.strVal("error") ?: "Container update progress could not be confirmed. Refresh before trying again."
                    )
                }
                val total = sumObj.intVal("total") ?: ids.size
                val successCount = sumObj.intVal("success") ?: results.values.count { it.success }
                val failed = (sumObj.intVal("failed") ?: 0) + (sumObj.intVal("blocked") ?: 0) + (sumObj.intVal("skipped") ?: 0)
                return ContainerBatchUpdateResponse(
                    success = failed == 0,
                    results = ids.mapNotNull { results[it] },
                    summary = ContainerBatchUpdateSummary(total = total, success = successCount, failed = failed)
                )
            }
            delay(500)
        }
    }

    suspend fun clearPendingContainerUpdate(containerId: String, environmentId: Int) {
        val (code, body) = requestJsonText(
            "/api/containers/pending-updates",
            method = "DELETE",
            environmentId = environmentId,
            extraQuery = listOf("containerId" to containerId)
        )
        validateStatus(code, body)
    }

    // MARK: - Container Logs & Live SSE Streaming

    suspend fun fetchContainerLogs(containerId: String, environmentId: Int, tail: Int = 200): String {
        val (code, body) = requestJsonText(
            "/api/containers/$containerId/logs",
            environmentId = environmentId,
            extraQuery = listOf("tail" to tail.toString())
        )
        if (code != 200) {
            if (code >= 500) {
                val o = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
                throw DockhandServiceError.LogsUnavailable(o?.strVal("details") ?: o?.strVal("error"))
            }
            throw DockhandServiceError.UnexpectedStatus(code)
        }
        return json.parseToJsonElement(body).jsonObject.strVal("logs").orEmpty()
    }

    suspend fun streamContainerLogs(
        containerId: String,
        environmentId: Int,
        tail: Int = 200,
        onEvent: suspend (ContainerLogEvent) -> Unit
    ) = withContext(Dispatchers.IO) {
        val url = buildUrl(
            "/api/containers/$containerId/logs/stream",
            environmentId = environmentId,
            extraQuery = listOf("tail" to tail.toString())
        )
        val req = Request.Builder()
            .url(url)
            .get()
            .header("Accept", "text/event-stream")
            .authorize()
            .build()

        val call = streamingClient.newCall(req)
        try {
            val response = executeCall(call)
            response.use { res ->
                DockhandProxyChallenge.detect(res)?.let { throw it }
                if (res.code != 200) {
                    val errBody = res.body?.string().orEmpty()
                    if (res.code >= 500) {
                        val o = runCatching { json.parseToJsonElement(errBody).jsonObject }.getOrNull()
                        throw DockhandServiceError.LogsUnavailable(o?.strVal("details") ?: o?.strVal("error"))
                    }
                    throw DockhandServiceError.UnexpectedStatus(res.code)
                }
                onEvent(ContainerLogEvent.Connected)
                val stream = res.body?.byteStream() ?: throw DockhandServiceError.InvalidResponse
                val reader = BufferedReader(InputStreamReader(stream, Charsets.UTF_8))
                var currentEvent: String? = null
                val dataLines = mutableListOf<String>()

                while (true) {
                    coroutineContext.ensureActive()
                    val line = reader.readLine() ?: break
                    if (line.startsWith(":")) continue
                    if (line.isEmpty()) {
                        val payload = dataLines.joinToString("\n")
                        val ev = currentEvent
                        currentEvent = null
                        dataLines.clear()
                        when (ev) {
                            "connected" -> onEvent(ContainerLogEvent.Connected)
                            "log" -> {
                                val text = runCatching {
                                    json.parseToJsonElement(payload).jsonObject.strVal("text")
                                }.getOrNull()
                                if (text != null) onEvent(ContainerLogEvent.Log(text))
                            }
                            "error" -> {
                                val errObj = runCatching { json.parseToJsonElement(payload).jsonObject }.getOrNull()
                                val msg = errObj?.strVal("error") ?: errObj?.strVal("reason") ?: payload
                                onEvent(ContainerLogEvent.ServerError(msg))
                            }
                            "end" -> onEvent(ContainerLogEvent.Ended)
                        }
                    } else if (line.startsWith("event:")) {
                        currentEvent = line.removePrefix("event:").trim()
                    } else if (line.startsWith("data:")) {
                        dataLines.add(line.removePrefix("data:").trim())
                    }
                }
            }
        } finally {
            call.cancel()
        }
    }

    // MARK: - Container Shell (Exec WebSocket)

    suspend fun fetchContainerShells(containerId: String, environmentId: Int): ContainerShellDetectionResult {
        val (code, body) = requestJsonText("/api/containers/$containerId/shells", environmentId = environmentId)
        validateStatus(code, body)
        return json.decodeFromString(body)
    }

    fun openContainerShellWebSocket(
        containerId: String,
        environmentId: Int,
        shell: String,
        user: String,
        listener: WebSocketListener
    ): WebSocket {
        val httpUrl = buildUrl(
            "/api/containers/$containerId/exec",
            extraQuery = listOf(
                "shell" to shell,
                "user" to user,
                "envId" to environmentId.toString()
            )
        )
        val req = Request.Builder()
            .url(httpUrl)
            .authorize()
            .build()
        return streamingClient.newWebSocket(req, listener)
    }

    // MARK: - Stacks, Compose, .env, Tags, Git

    suspend fun fetchStacks(environmentId: Int): List<StackSummary> {
        val (code, body) = requestJsonText("/api/stacks", environmentId = environmentId)
        validateStatus(code, body)
        return json.decodeFromString(body)
    }

    suspend fun fetchStackEditorDocument(name: String, environmentId: Int): StackEditorDocument {
        val (cCode, cBody) = requestJsonText("/api/stacks/$name/compose", environmentId = environmentId)
        if (cCode != 200 && cCode != 404) validateStatus(cCode, cBody)
        val composeDoc = json.decodeFromString<StackComposeDocument>(cBody)

        val (eCode, eBody) = requestJsonText("/api/stacks/$name/env/raw", environmentId = environmentId)
        validateStatus(eCode, eBody)
        val envDoc = json.decodeFromString<RawEnvDocument>(eBody)

        return StackEditorDocument(
            composeContent = composeDoc.content.orEmpty(),
            envContent = envDoc.content,
            composePath = composeDoc.composePath,
            envPath = composeDoc.envPath,
            suggestedEnvPath = composeDoc.suggestedEnvPath,
            needsFileLocation = composeDoc.needsFileLocation ?: false,
            noEnvFile = envDoc.noEnvFile ?: false,
            composeError = composeDoc.error
        )
    }

    suspend fun fetchStackEnvVariables(name: String, environmentId: Int): List<StackEnvVariable> {
        val (code, body) = requestJsonText("/api/stacks/$name/env", environmentId = environmentId)
        validateStatus(code, body)
        val obj = json.parseToJsonElement(body).jsonObject
        return obj["variables"]?.jsonArray?.mapNotNull { el ->
            val v = el.jsonObject
            val key = v.strVal("key") ?: return@mapNotNull null
            StackEnvVariable(
                key = key,
                value = v.strVal("value").orEmpty(),
                isSecret = v.boolVal("isSecret") ?: false
            )
        } ?: emptyList()
    }

    suspend fun updateStackCompose(
        name: String,
        environmentId: Int,
        content: String,
        composePath: String?,
        envPath: String?
    ) {
        val payload = buildJsonObject {
            put("content", content)
            put("restart", false)
            if (composePath != null) put("composePath", composePath)
            if (envPath != null) put("envPath", envPath)
        }.toString()
        val (code, body) = requestJsonText(
            "/api/stacks/$name/compose",
            method = "PUT",
            environmentId = environmentId,
            bodyJson = payload
        )
        validateStatus(code, body)
        val o = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
        if (o?.boolVal("success") == false) {
            throw DockhandServiceError.Message(o.strVal("error") ?: "Failed to save compose file")
        }
    }

    suspend fun updateStackEnvFile(name: String, environmentId: Int, content: String) {
        val payload = buildJsonObject { put("content", content) }.toString()
        val (code, body) = requestJsonText(
            "/api/stacks/$name/env/raw",
            method = "PUT",
            environmentId = environmentId,
            bodyJson = payload
        )
        validateStatus(code, body)
        val o = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
        if (o?.boolVal("success") == false) {
            throw DockhandServiceError.Message(o.strVal("error") ?: "Failed to save .env")
        }
    }

    suspend fun createStack(name: String, compose: String, envContent: String, environmentId: Int) {
        val payload = buildJsonObject {
            put("name", name)
            put("compose", compose)
            put("rawEnvContent", envContent)
            put("start", false)
        }.toString()
        val (code, body) = requestJsonText(
            "/api/stacks",
            method = "POST",
            environmentId = environmentId,
            bodyJson = payload
        )
        validateStatus(code, body)
        val o = json.parseToJsonElement(body).jsonObject
        if (o.boolVal("success") != true) {
            throw DockhandServiceError.Message(o.strVal("error") ?: "Failed to create stack")
        }
    }

    suspend fun stackAction(action: StackAction, stackName: String, environmentId: Int) {
        val (code, body) = requestJsonText(
            "/api/stacks/$stackName/${action.endpoint}",
            method = "POST",
            environmentId = environmentId
        )
        validateStatus(code, body)
        val o = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
        if (o?.boolVal("success") == true || o?.strVal("status") == "complete") return
        val err = o?.strVal("error")
        if (!err.isNullOrBlank()) throw DockhandServiceError.Message(err)
    }

    suspend fun startStackRedeploy(
        stackName: String,
        environmentId: Int,
        options: StackDeployOptions
    ): StackRedeployStartResult {
        val payload = buildJsonObject {
            put("pull", options.pull)
            put("build", options.build)
            put("forceRecreate", options.forceRecreate)
        }.toString()
        val (code, body) = requestJsonText(
            "/api/stacks/$stackName/deploy",
            method = "POST",
            environmentId = environmentId,
            bodyJson = payload,
            accept = "text/event-stream"
        )
        validateStatus(code, body)
        return decodeStackDeployResponse(body)
    }

    suspend fun resolveGitStack(name: String, environmentId: Int): GitStackDeployment {
        val (code, body) = requestJsonText("/api/git/stacks", environmentId = environmentId)
        validateStatus(code, body)
        val list = json.decodeFromString<List<GitStackDeployment>>(body)
        val matches = list.filter { it.stackName == name && it.environmentId == environmentId && it.id > 0 }
        return matches.singleOrNull()
            ?: throw DockhandServiceError.Message("Git stack could not be identified in this environment. Refresh the stack and try again.")
    }

    suspend fun startGitStackRedeploy(stack: GitStackDeployment, environmentId: Int): StackRedeployStartResult {
        if (stack.environmentId != environmentId || stack.id <= 0) throw DockhandServiceError.InvalidResponse
        val (code, body) = requestJsonText(
            "/api/git/stacks/${stack.id}/deploy",
            method = "POST",
            accept = "text/event-stream"
        )
        validateStatus(code, body)
        return decodeStackDeployResponse(body)
    }

    private fun decodeStackDeployResponse(body: String): StackRedeployStartResult {
        val obj = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
        val jobId = obj?.strVal("jobId")
        if (!jobId.isNullOrBlank()) return StackRedeployStartResult.Job(jobId)
        val result = json.decodeFromString<StackRedeployResult>(body)
        if (result.success == null && result.error == null && result.status != "complete") {
            throw DockhandServiceError.InvalidResponse
        }
        return StackRedeployStartResult.Completed(result)
    }

    suspend fun fetchStackRedeployJob(jobId: String): StackRedeployJobSnapshot {
        val (code, body) = requestJsonText("/api/jobs/$jobId")
        if (code in 500..599) throw DockhandServiceError.UnexpectedStatus(code)
        validateStatus(code, body)
        return json.decodeFromString(body)
    }

    suspend fun deleteStack(stackName: String, environmentId: Int, deleteVolumes: Boolean) {
        val extra = buildList {
            add("force" to "true")
            if (deleteVolumes) add("volumes" to "true")
        }
        val (code, body) = requestJsonText(
            "/api/stacks/$stackName",
            method = "DELETE",
            environmentId = environmentId,
            extraQuery = extra
        )
        validateStatus(code, body)
        val o = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
        if (o?.boolVal("success") == true || o?.strVal("status") == "complete") return
        val err = o?.strVal("error")
        if (!err.isNullOrBlank()) throw DockhandServiceError.Message(err)
    }

    // MARK: - Stack Tags

    suspend fun fetchStackTags(environmentId: Int): StackTags {
        val (cCode, cBody) = requestJsonText("/api/tags")
        validateStatus(cCode, cBody)
        val catalogObj = json.parseToJsonElement(cBody).jsonObject
        val catalog = catalogObj["tags"]?.let { json.decodeFromJsonElement<List<StackTag>>(it) }.orEmpty()
            .sortedBy { it.name.lowercase() }

        val (aCode, aBody) = requestJsonText("/api/stack-tags", environmentId = environmentId)
        validateStatus(aCode, aBody)
        val assignments = json.decodeFromString<Map<String, List<Int>>>(aBody)
        return StackTags(catalog = catalog, assignments = assignments)
    }

    suspend fun saveTag(tag: StackTag, delete: Boolean = false) {
        val payload = buildJsonObject {
            put("name", tag.name)
            put("color", tag.color)
        }.toString()
        if (tag.id == 0 && !delete) {
            val (code, body) = requestJsonText("/api/tags", method = "POST", bodyJson = payload)
            validateStatus(code, body)
        } else {
            if (tag.id <= 0) throw DockhandServiceError.InvalidResponse
            val (code, body) = requestJsonText(
                "/api/tags/${tag.id}",
                method = if (delete) "DELETE" else "PUT",
                bodyJson = if (delete) null else payload
            )
            validateStatus(code, body)
        }
    }

    suspend fun setStackTag(tagId: Int, assigned: Boolean, stackName: String, environmentId: Int) {
        val path = "/api/stacks/$stackName/tags"
        val (gCode, gBody) = requestJsonText(path, environmentId = environmentId)
        validateStatus(gCode, gBody)
        val currentIds = json.parseToJsonElement(gBody).jsonObject["tagIds"]?.jsonArray
            ?.mapNotNull { it.jsonPrimitive.intOrNull }?.toMutableSet() ?: mutableSetOf()
        val before = currentIds.toSet()
        if (assigned) currentIds.add(tagId) else currentIds.remove(tagId)
        if (currentIds == before) return
        val payload = buildJsonObject {
            putJsonArray("tagIds") { currentIds.sorted().forEach { add(it) } }
        }.toString()
        val (pCode, pBody) = requestJsonText(path, method = "PUT", environmentId = environmentId, bodyJson = payload)
        validateStatus(pCode, pBody)
    }

    // MARK: - Git Repositories & Sources

    suspend fun fetchGitRepositories(): List<GitRepository> {
        val (code, body) = requestJsonText("/api/git/repositories")
        validateStatus(code, body)
        return json.decodeFromString<List<GitRepository>>(body)
            .filter { it.id > 0 }
            .sortedBy { it.name.lowercase() }
    }

    suspend fun fetchGitCredentials(): List<GitCredentialChoice> {
        val (code, body) = requestJsonText("/api/git/credentials")
        validateStatus(code, body)
        return json.decodeFromString(body)
    }

    suspend fun connectGitRepository(name: String, url: String, branch: String, credentialId: Int?): GitRepository {
        val payload = buildJsonObject {
            put("name", name.trim())
            put("url", url.trim())
            put("branch", branch.trim())
            if (credentialId != null) put("credentialId", credentialId) else put("credentialId", JsonNull)
        }.toString()
        val (code, body) = requestJsonText("/api/git/repositories", method = "POST", bodyJson = payload)
        validateStatus(code, body)
        return json.decodeFromString(body)
    }

    suspend fun fetchGitBranches(repositoryId: Int): List<String> {
        val payload = buildJsonObject { put("repositoryId", repositoryId) }.toString()
        val (code, body) = requestJsonText("/api/git/branches", method = "POST", bodyJson = payload)
        validateStatus(code, body)
        val arr = json.parseToJsonElement(body).jsonObject["branches"]?.jsonArray ?: return emptyList()
        return arr.mapNotNull { it.jsonObject.strVal("name") }.distinct().sorted()
    }

    suspend fun fetchGitSources(environmentId: Int): List<GitSource> {
        val (code, body) = requestJsonText("/api/git/stacks", environmentId = environmentId)
        validateStatus(code, body)
        return json.decodeFromString<List<GitSource>>(body)
            .filter { it.environmentId == environmentId && it.id > 0 }
    }

    suspend fun saveGitSource(
        settings: GitSourceSettings,
        name: String,
        repositoryId: Int,
        environmentId: Int,
        existing: GitSource?
    ): GitSource {
        val old = existing?.let { GitSourceSettings.from(it) }
        val payload = buildJsonObject {
            put("deployNow", false)
            if (settings.composePath != old?.composePath) put("composePath", settings.composePath)
            if (settings.buildOnDeploy != old?.buildOnDeploy) put("buildOnDeploy", settings.buildOnDeploy)
            if (settings.repullImages != old?.repullImages) put("repullImages", settings.repullImages)
            if (settings.forceRedeploy != old?.forceRedeploy) put("forceRedeploy", settings.forceRedeploy)
            if (settings.branch != old?.branch) {
                if (settings.branch.isEmpty()) put("branch", JsonNull) else put("branch", settings.branch)
            }
            if (settings.envFilePath != old?.envFilePath) {
                if (settings.envFilePath.isEmpty()) put("envFilePath", JsonNull) else put("envFilePath", settings.envFilePath)
            }
            if (existing == null) {
                put("stackName", name)
                put("repositoryId", repositoryId)
                put("environmentId", environmentId)
            }
        }.toString()

        val path = existing?.let { "/api/git/stacks/${it.id}" } ?: "/api/git/stacks"
        val (code, body) = requestJsonText(
            path,
            method = if (existing == null) "POST" else "PUT",
            bodyJson = payload
        )
        validateStatus(code, body)
        return json.decodeFromString(body)
    }

    // MARK: - Images

    suspend fun fetchImages(environmentId: Int): List<ImageSummary> {
        val (code, body) = requestJsonText("/api/images", environmentId = environmentId)
        validateStatus(code, body)
        return json.decodeFromString(body)
    }

    suspend fun startImagePull(imageName: String, environmentId: Int): ImagePullStartResult {
        val payload = buildJsonObject {
            put("image", imageName)
            put("scanAfterPull", false)
        }.toString()
        val (code, body) = requestJsonText(
            "/api/images/pull",
            method = "POST",
            environmentId = environmentId,
            bodyJson = payload,
            accept = "*/*"
        )
        validateStatus(code, body)
        val obj = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
        val jobId = obj?.strVal("jobId")
        if (!jobId.isNullOrBlank()) return ImagePullStartResult.Job(jobId)
        val ev = json.decodeFromString<ImagePullProgressEvent>(body)
        if (!ev.error.isNullOrBlank()) throw DockhandServiceError.Message(ev.error)
        if (ev.status == "complete") return ImagePullStartResult.Completed(ev)
        throw DockhandServiceError.InvalidResponse
    }

    suspend fun fetchImagePullJob(jobId: String): ImagePullJobSnapshot {
        val (code, body) = requestJsonText("/api/jobs/$jobId")
        validateStatus(code, body)
        return json.decodeFromString(body)
    }

    suspend fun pruneImages(environmentId: Int, danglingOnly: Boolean): ImagePruneResult {
        val extra = if (danglingOnly) emptyList() else listOf("dangling" to "false")
        val (code, body) = requestJsonText(
            "/api/prune/images",
            method = "POST",
            environmentId = environmentId,
            extraQuery = extra
        )
        validateStatus(code, body)
        var obj = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
        val jobId = obj?.strVal("jobId")
        if (!jobId.isNullOrBlank()) {
            while (true) {
                val jobObj = fetchJobObject(jobId)
                val status = jobObj.strVal("status") ?: "running"
                if (status != "running") {
                    obj = jobObj.objVal("result")
                        ?: jobObj["lines"]?.jsonArray
                            ?.lastOrNull { it.jsonObject.strVal("event") == "result" }
                            ?.jsonObject?.objVal("data")
                        ?: jobObj
                    break
                }
                delay(400)
            }
        }
        val err = obj?.strVal("error")
        if (obj?.boolVal("success") == false && !err.isNullOrBlank()) {
            throw DockhandServiceError.Message(err)
        }
        val resultObj = obj?.objVal("result") ?: obj
        val deletedEntries = resultObj?.get("ImagesDeleted")
            ?.takeIf { it !is JsonNull }
            ?.let { runCatching { it.jsonArray }.getOrNull() }
            ?.mapNotNull { el ->
                val e = runCatching { el.jsonObject }.getOrNull() ?: return@mapNotNull null
                ImagePruneDeletedEntry(
                    untagged = e.strVal("Untagged") ?: e.strVal("untagged"),
                    deleted = e.strVal("Deleted") ?: e.strVal("deleted")
                )
            }
            .orEmpty()
        val spaceReclaimed = resultObj?.longVal("SpaceReclaimed") ?: resultObj?.longVal("spaceReclaimed")
        return ImagePruneResult(
            imagesPruned = ImagePruneResult.countDeleted(deletedEntries),
            spaceReclaimed = spaceReclaimed
        )
    }

    suspend fun tagImage(imageId: String, environmentId: Int, repo: String, tag: String) {
        val payload = buildJsonObject {
            put("repo", repo)
            put("tag", tag)
        }.toString()
        val (code, body) = requestJsonText(
            "/api/images/$imageId/tag",
            method = "POST",
            environmentId = environmentId,
            bodyJson = payload
        )
        validateStatus(code, body)
        val o = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
        if (o?.boolVal("success") != true) {
            throw DockhandServiceError.Message(o?.strVal("error") ?: "Failed to tag image")
        }
    }

    suspend fun deleteImage(imageReference: String, environmentId: Int) {
        val (code, body) = requestJsonText(
            "/api/images/$imageReference",
            method = "DELETE",
            environmentId = environmentId
        )
        validateStatus(code, body)
        val o = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
        if (o?.boolVal("success") == true || o?.strVal("status") == "complete") return
        val err = o?.strVal("error")
        if (!err.isNullOrBlank()) throw DockhandServiceError.Message(err)
    }

    suspend fun deleteImageTag(imageTag: String, environmentId: Int) {
        val payload = buildJsonObject {
            put("operation", "remove")
            put("entityType", "images")
            putJsonArray("items") {
                addJsonObject {
                    put("id", imageTag)
                    put("name", imageTag)
                }
            }
        }.toString()
        val (code, body) = requestJsonText(
            "/api/batch",
            method = "POST",
            environmentId = environmentId,
            bodyJson = payload
        )
        validateStatus(code, body)
        val o = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
        val failed = o?.objVal("summary")?.intVal("failed")
        if (failed == 0 || o?.strVal("type") == "complete") return
        val err = o?.strVal("error")
        if (!err.isNullOrBlank()) throw DockhandServiceError.Message(err)
    }

    suspend fun scanImage(imageName: String, environmentId: Int): ImageScanDocument {
        val payload = buildJsonObject { put("imageName", imageName) }.toString()
        val (code, body) = requestJsonText(
            "/api/images/scan",
            method = "POST",
            environmentId = environmentId,
            bodyJson = payload
        )
        validateStatus(code, body)
        val o = json.parseToJsonElement(body).jsonObject
        val err = o.strVal("error")
        if (!err.isNullOrBlank()) throw DockhandServiceError.Message(err)
        val results = o["results"]?.jsonArray?.map { el ->
            val r = el.jsonObject
            val target = r.strVal("target")
            val vuln = r.strVal("vulnerability")
            if (target != null && vuln != null) "$target: $vuln" else r.toString()
        } ?: emptyList()
        return ImageScanDocument(
            stage = o.strVal("stage") ?: "complete",
            message = o.strVal("message") ?: "Scan complete",
            progress = o.intVal("progress"),
            results = results
        )
    }

    // MARK: - Backups

    suspend fun fetchBackupConfigs(environmentId: Int): List<BackupConfigSnapshot>? {
        val (code, body) = requestJsonText("/api/backup/configs", environmentId = environmentId)
        if (code == 404) return null
        validateStatus(code, body)
        val arr = json.parseToJsonElement(body).jsonArray
        return arr.mapNotNull { el ->
            val o = el.jsonObject
            val id = o.intVal("id") ?: return@mapNotNull null
            val targetName = o.strVal("targetName") ?: return@mapNotNull null
            val destId = o.intVal("destinationId") ?: return@mapNotNull null
            val selVols = parseEmbeddedJson(o["selectedVolumes"])?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull }.orEmpty()
            val retObj = parseEmbeddedJson(o["retention"])?.jsonObject
            val retention = listOf("keepLast", "keepHourly", "keepDaily", "keepWeekly", "keepMonthly", "keepYearly")
                .mapNotNull { key -> retObj?.intVal(key)?.takeIf { it > 0 }?.let { BackupRetentionRule(key, it) } }
            val tags = parseEmbeddedJson(o["tags"])?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull }.orEmpty()
            BackupConfigSnapshot(
                id = id,
                type = o.strVal("type") ?: "container",
                targetName = targetName,
                environmentId = o.intVal("environmentId"),
                destinationId = destId,
                enabled = o.boolVal("enabled") ?: true,
                stopBeforeBackup = o.boolVal("stopBeforeBackup") ?: false,
                schedule = o.strVal("schedule")?.takeIf { it.isNotEmpty() },
                lastBackupAt = o.strVal("lastBackupAt"),
                lastBackupStatus = o.strVal("lastBackupStatus"),
                allVolumes = o.boolVal("allVolumes") ?: true,
                selectedVolumes = selVols,
                retention = retention,
                tags = tags
            )
        }
    }

    suspend fun fetchBackupDestinations(environmentId: Int): List<BackupDestinationSnapshot> {
        val (code, body) = requestJsonText("/api/backup/destinations", environmentId = environmentId)
        validateStatus(code, body)
        return json.parseToJsonElement(body).jsonArray.mapNotNull { el ->
            val o = el.jsonObject
            val id = o.intVal("id") ?: return@mapNotNull null
            val name = o.strVal("name") ?: return@mapNotNull null
            BackupDestinationSnapshot(
                id = id,
                name = name,
                repository = o.strVal("repository").orEmpty(),
                hostPath = o.strVal("hostPath"),
                lastTestAt = o.strVal("lastTestAt"),
                lastTestStatus = o.strVal("lastTestStatus"),
                lastTestError = o.strVal("lastTestError")
            )
        }
    }

    suspend fun testBackupDestination(id: Int, environmentId: Int): String? {
        val (code, body) = requestJsonText(
            "/api/backup/destinations/$id/test",
            method = "POST",
            environmentId = environmentId
        )
        validateStatus(code, body)
        val o = json.parseToJsonElement(body).jsonObject
        if (o.boolVal("success") == true) return null
        return o.strVal("error") ?: o.strVal("status") ?: "Connection test failed"
    }

    suspend fun fetchBackupExecutions(configId: Int, environmentId: Int): List<BackupExecutionSnapshot> {
        val (code, body) = requestJsonText(
            "/api/schedules/executions",
            environmentId = environmentId,
            extraQuery = listOf(
                "scheduleType" to "backup",
                "scheduleId" to configId.toString(),
                "limit" to "20"
            )
        )
        validateStatus(code, body)
        val arr = json.parseToJsonElement(body).jsonObject["executions"]?.jsonArray ?: return emptyList()
        return arr.mapNotNull { el ->
            val o = el.jsonObject
            val id = o.intVal("id") ?: return@mapNotNull null
            val details = o.objVal("details")
            val snapId = details?.strVal("snapshotId")
            BackupExecutionSnapshot(
                id = id,
                triggeredBy = o.strVal("triggeredBy"),
                startedAt = o.strVal("startedAt") ?: o.strVal("triggeredAt"),
                durationMilliseconds = o.longVal("duration"),
                status = o.strVal("status"),
                errorMessage = o.strVal("errorMessage"),
                snapshotShortId = snapId?.take(8),
                dataAdded = details?.longVal("dataAdded")
            )
        }
    }

    suspend fun fetchBackupSnapshots(configId: Int): List<BackupSnapshotSummary> {
        val (code, body) = requestJsonText(
            "/api/backup/snapshots",
            extraQuery = listOf("configId" to configId.toString()),
            accept = "*/*"
        )
        validateStatus(code, body)
        val jobId = json.parseToJsonElement(body).jsonObject.strVal("jobId")
            ?: throw DockhandServiceError.InvalidResponse
        var jobObj = fetchJobObject(jobId)
        while (jobObj.strVal("status") == "running") {
            delay(500)
            jobObj = fetchJobObject(jobId)
        }
        if (jobObj.strVal("status") == "error") {
            val detail = jobObj.objVal("result")?.strVal("error")
            throw DockhandServiceError.Message(detail ?: "Snapshots could not be loaded")
        }
        val arr = jobObj["result"]?.let { runCatching { it.jsonArray }.getOrNull() } ?: return emptyList()
        return arr.mapNotNull { el ->
            val o = el.jsonObject
            val id = o.strVal("id") ?: return@mapNotNull null
            BackupSnapshotSummary(
                id = id,
                shortId = o.strVal("shortId") ?: id.take(8),
                time = o.strVal("time")
            )
        }.sortedByDescending { it.time.orEmpty() }
    }

    suspend fun startBackupRun(configId: Int): String {
        val (code, body) = requestJsonText(
            "/api/backup/configs/$configId/run",
            method = "POST",
            accept = "*/*"
        )
        validateStatus(code, body)
        return json.parseToJsonElement(body).jsonObject.strVal("jobId")
            ?: throw DockhandServiceError.InvalidResponse
    }

    suspend fun fetchBackupRunJob(jobId: String): BackupRunJobSnapshot {
        val o = fetchJobObject(jobId)
        val lines = o["lines"]?.jsonArray ?: JsonArray(emptyList())
        val messages = lines.mapNotNull { el ->
            val lo = el.jsonObject
            if (lo.strVal("event") == "result") return@mapNotNull null
            val data = lo.objVal("data") ?: return@mapNotNull null
            (data.strVal("message") ?: data.strVal("status"))?.trim()?.takeIf { it.isNotEmpty() }
        }
        val result = o.objVal("result")
            ?: lines.lastOrNull { it.jsonObject.strVal("event") == "result" }?.jsonObject?.objVal("data")
        val detail = result?.strVal("error") ?: result?.strVal("reason") ?: result?.strVal("warning")
        return BackupRunJobSnapshot(
            status = o.strVal("status") ?: "running",
            messages = messages,
            resultStatus = result?.strVal("status"),
            resultDetail = detail
        )
    }

    suspend fun stopBackupRun(configId: Int, environmentId: Int) {
        val (code, body) = requestJsonText(
            "/api/backup/configs/$configId/stop",
            method = "POST",
            environmentId = environmentId
        )
        validateStatus(code, body)
    }

    private suspend fun fetchJobObject(jobId: String): JsonObject {
        val (code, body) = requestJsonText("/api/jobs/$jobId")
        validateStatus(code, body)
        return json.parseToJsonElement(body).jsonObject
    }

    private fun parseEmbeddedJson(el: JsonElement?): JsonElement? {
        if (el == null || el is JsonNull) return null
        if (el is JsonPrimitive && el.isString) {
            return runCatching { json.parseToJsonElement(el.content) }.getOrNull()
        }
        return el
    }

    // MARK: - Container & Stack Icons (selfh.st + custom overrides)

    suspend fun fetchSelfhstManifest(): Set<String> {
        val (code, body) = requestJsonText("/api/icons/selfhst-manifest")
        if (code !in 200..299 || body.isBlank()) return emptySet()
        val arr = runCatching { json.parseToJsonElement(body).jsonArray }.getOrNull() ?: return emptySet()
        val refs = HashSet<String>(arr.size)
        for (el in arr) {
            val o = runCatching { el.jsonObject }.getOrNull() ?: continue
            val ref = o.strVal("Reference")?.lowercase() ?: continue
            val hasAsset = o.strVal("SVG").equals("Yes", ignoreCase = true) ||
                o.strVal("WebP").equals("Yes", ignoreCase = true) ||
                o.strVal("PNG").equals("Yes", ignoreCase = true)
            if (hasAsset) refs.add(ref)
        }
        return refs
    }

    suspend fun fetchSelfhstIconsBatch(refs: List<String>): Map<String, String> {
        if (refs.isEmpty()) return emptyMap()
        val payload = buildJsonObject {
            putJsonArray("refs") {
                refs.distinct().take(200).forEach { add(it) }
            }
        }.toString()
        val (code, body) = requestJsonText(
            path = "/api/icons/selfhst/batch",
            method = "POST",
            bodyJson = payload
        )
        if (code !in 200..299 || body.isBlank()) return emptyMap()
        val iconsObj = runCatching {
            json.parseToJsonElement(body).jsonObject["icons"]?.jsonObject
        }.getOrNull() ?: return emptyMap()
        return buildMap {
            for ((k, v) in iconsObj) {
                val uri = runCatching { v.jsonPrimitive.contentOrNull }.getOrNull()
                if (!uri.isNullOrBlank()) put(k.lowercase(), uri)
            }
        }
    }

    suspend fun fetchContainerIconOverrides(environmentId: Int): Map<String, String> {
        val (code, body) = requestJsonText("/api/container-icons", environmentId = environmentId)
        if (code !in 200..299 || body.isBlank()) return emptyMap()
        val obj = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return emptyMap()
        return buildMap {
            for ((k, v) in obj) {
                val value = runCatching { v.jsonPrimitive.contentOrNull?.trim() }.getOrNull()
                if (!value.isNullOrBlank()) put(k, value)
            }
        }
    }

    suspend fun fetchRawIconBytes(path: String, environmentId: Int? = null): Pair<String, ByteArray>? {
        val url = buildUrl(path, environmentId = environmentId)
        val req = Request.Builder()
            .url(url)
            .get()
            .header("Accept", "image/*,*/*")
            .authorize()
            .build()
        var currentRequest = req
        var redirects = 0
        while (true) {
            val response = executeCall(client.newCall(currentRequest))
            var nextRequest: Request? = null
            var result: Pair<String, ByteArray>? = null
            response.use { res ->
                if (res.code in 300..399) {
                    val loc = res.header("Location")
                    val resolved = loc?.let { currentRequest.url.resolve(it) }
                    if (resolved != null && DockhandRedirectPolicy.allows(currentRequest.url, resolved) && redirects < 5) {
                        redirects++
                        nextRequest = currentRequest.newBuilder().url(resolved).build()
                    }
                } else if (res.code in 200..299) {
                    val contentType = res.header("Content-Type")?.substringBefore(';')?.trim()?.lowercase().orEmpty()
                    val bytes = withContext(Dispatchers.IO) { res.body?.bytes() }
                    if (bytes != null && bytes.isNotEmpty()) {
                        result = contentType to bytes
                    }
                }
            }
            if (nextRequest != null) {
                currentRequest = nextRequest!!
                continue
            }
            return result
        }
    }

    // MARK: - JSON helper extensions

    private fun JsonObject.strVal(key: String): String? {
        val el = this[key] ?: return null
        if (el is JsonNull) return null
        return runCatching { el.jsonPrimitive.contentOrNull?.trim()?.takeIf { it.isNotEmpty() } }.getOrNull()
    }

    private fun JsonObject.intVal(key: String): Int? =
        runCatching { this[key]?.jsonPrimitive?.intOrNull ?: this[key]?.jsonPrimitive?.doubleOrNull?.toInt() }.getOrNull()

    private fun JsonObject.longVal(key: String): Long? =
        runCatching { this[key]?.jsonPrimitive?.longOrNull ?: this[key]?.jsonPrimitive?.doubleOrNull?.toLong() }.getOrNull()

    private fun JsonObject.doubleVal(key: String): Double? =
        runCatching { this[key]?.jsonPrimitive?.doubleOrNull }.getOrNull()

    private fun JsonObject.boolVal(key: String): Boolean? =
        runCatching { this[key]?.jsonPrimitive?.booleanOrNull }.getOrNull()

    private fun JsonObject.objVal(key: String): JsonObject? =
        runCatching { this[key]?.takeIf { it !is JsonNull }?.jsonObject }.getOrNull()
}
