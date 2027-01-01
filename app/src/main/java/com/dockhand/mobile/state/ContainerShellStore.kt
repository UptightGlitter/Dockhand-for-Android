package com.dockhand.mobile.state

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.dockhand.mobile.data.models.ContainerShellDetectionResult
import com.dockhand.mobile.data.models.DockhandConnectionScope
import com.dockhand.mobile.data.network.DockhandHttpClient
import com.dockhand.mobile.data.network.DockhandProxyChallenge
import com.dockhand.mobile.data.network.dockhandUserFacingMessage
import com.dockhand.mobile.data.network.isDockhandCancellation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener

enum class ContainerShellStatus(val label: String) {
    IDLE("Idle"),
    DETECTING("Detecting shells"),
    CONNECTING("Connecting"),
    CONNECTED("Connected"),
    DISCONNECTED("Disconnected"),
    ENDED("Session ended"),
    ERROR("Error")
}

class ContainerShellStore(private val uiScope: CoroutineScope) {
    var shellDetection by mutableStateOf<ContainerShellDetectionResult?>(null)
        private set
    var selectedShell by mutableStateOf("/bin/sh")
    var selectedUser by mutableStateOf("root")
    var customUserInput by mutableStateOf("")
    var customUsers by mutableStateOf<List<String>>(emptyList())
        private set
    var status by mutableStateOf(ContainerShellStatus.IDLE)
        private set
    var isDetectingShells by mutableStateOf(false)
        private set
    var isConnected by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var terminalText by mutableStateOf("")
        private set

    private var webSocket: WebSocket? = null
    private var prefKey: String = ""
    private val ansiStrip = Regex("\u001B\\[[0-?]*[ -/]*[@-~]|\u001B\\][^\u0007]*\u0007")

    fun configure(containerId: String, scope: DockhandConnectionScope, appModel: AppModel) {
        prefKey = "dockhand.shell.${scope.profileId ?: "none"}.${scope.environmentId ?: -1}.$containerId"
        customUsers = appModel.preferences.loadCustomShellUsers()
        selectedShell = appModel.preferences.shellPreference("$prefKey.shell", "/bin/sh")
        selectedUser = appModel.preferences.shellPreference("$prefKey.user", "root")
    }

    suspend fun detectShells(containerId: String, appModel: AppModel) {
        val baseUrl = appModel.normalizedBaseUrl ?: return
        val envId = appModel.selectedEnvironment?.id ?: return
        isDetectingShells = true
        error = null
        if (status == ContainerShellStatus.IDLE) status = ContainerShellStatus.DETECTING
        try {
            val result = appModel.service(baseUrl).fetchContainerShells(containerId, envId)
            shellDetection = result
            result.bestShell(selectedShell)?.let { selectedShell = it }
            if (!result.error.isNullOrBlank()) error = result.error
            if (status == ContainerShellStatus.DETECTING) status = ContainerShellStatus.IDLE
        } catch (e: Throwable) {
            if (e.isDockhandCancellation) {
                status = ContainerShellStatus.IDLE
            } else {
                error = e.dockhandUserFacingMessage
                status = ContainerShellStatus.ERROR
            }
        } finally {
            isDetectingShells = false
        }
    }

    fun connect(containerId: String, containerName: String, appModel: AppModel) {
        disconnect(ContainerShellStatus.CONNECTING)
        val baseUrl = appModel.normalizedBaseUrl ?: return
        val envId = appModel.selectedEnvironment?.id ?: return

        error = null
        status = ContainerShellStatus.CONNECTING
        appendOutput("Connecting to $containerName...\n")
        appendOutput("Shell: $selectedShell, User: ${selectedUser.ifEmpty { "container default" }}\n")
        appModel.preferences.setShellPreference("$prefKey.shell", selectedShell)
        appModel.preferences.setShellPreference("$prefKey.user", selectedUser)

        val svc = appModel.service(baseUrl)
        webSocket = svc.openContainerShellWebSocket(
            containerId = containerId,
            environmentId = envId,
            shell = selectedShell,
            user = selectedUser,
            listener = object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    uiScope.launch(Dispatchers.Main) {
                        isConnected = true
                        status = ContainerShellStatus.CONNECTED
                        sendResize(80, 24)
                    }
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    uiScope.launch(Dispatchers.Main) {
                        handlePayload(text)
                    }
                }

                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    uiScope.launch(Dispatchers.Main) {
                        isConnected = false
                        if (status != ContainerShellStatus.ENDED) {
                            status = ContainerShellStatus.DISCONNECTED
                        }
                    }
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    uiScope.launch(Dispatchers.Main) {
                        isConnected = false
                        if (status != ContainerShellStatus.ENDED && status != ContainerShellStatus.DISCONNECTED) {
                            val resolved = DockhandProxyChallenge.detect(response) ?: t
                            val msg = resolved.dockhandUserFacingMessage
                            error = msg
                            status = ContainerShellStatus.ERROR
                            appendOutput("\nError: $msg\n")
                        }
                    }
                }
            }
        )
    }

    fun disconnect(nextStatus: ContainerShellStatus = ContainerShellStatus.DISCONNECTED) {
        webSocket?.close(1001, "User closed")
        webSocket = null
        isConnected = false
        status = nextStatus
    }

    fun sendInput(data: String) {
        val ws = webSocket ?: return
        if (!isConnected) return
        val payload = buildJsonObject {
            put("type", "input")
            put("data", data)
        }.toString()
        ws.send(payload)
    }

    fun sendResize(cols: Int, rows: Int) {
        val ws = webSocket ?: return
        if (!isConnected) return
        val payload = buildJsonObject {
            put("type", "resize")
            put("cols", cols)
            put("rows", rows)
        }.toString()
        ws.send(payload)
    }

    fun commitCustomUser(appModel: AppModel) {
        val trimmed = customUserInput.trim()
        if (trimmed.isEmpty()) return
        selectedUser = trimmed
        customUserInput = ""
        if (trimmed !in setOf("root", "nobody", "") && trimmed !in customUsers) {
            customUsers = (customUsers + trimmed).sorted()
            appModel.preferences.saveCustomShellUsers(customUsers)
        }
    }

    fun removeCustomUser(user: String, appModel: AppModel) {
        customUsers = customUsers.filterNot { it == user }
        appModel.preferences.saveCustomShellUsers(customUsers)
        if (selectedUser == user) selectedUser = "root"
    }

    fun clear() {
        terminalText = ""
    }

    private fun handlePayload(payload: String) {
        val obj = runCatching { DockhandHttpClient.json.parseToJsonElement(payload).jsonObject }.getOrNull()
        if (obj == null) {
            appendOutput(payload)
            return
        }
        when (obj["type"]?.jsonPrimitive?.contentOrNull) {
            "output" -> obj["data"]?.jsonPrimitive?.contentOrNull?.let { appendOutput(it) }
            "error" -> {
                val msg = obj["message"]?.jsonPrimitive?.contentOrNull ?: "Shell error"
                error = msg
                status = ContainerShellStatus.ERROR
                appendOutput("\nError: $msg\n")
            }
            "exit" -> {
                isConnected = false
                status = ContainerShellStatus.ENDED
                appendOutput("\nSession ended.\n")
            }
        }
    }

    private fun appendOutput(chunk: String) {
        val clean = chunk.replace(ansiStrip, "").replace("\r\n", "\n").replace("\r", "")
        val combined = terminalText + clean
        terminalText = if (combined.length > 100_000) combined.takeLast(100_000) else combined
    }
}
