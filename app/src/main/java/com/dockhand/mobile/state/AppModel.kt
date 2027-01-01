package com.dockhand.mobile.state

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.dockhand.mobile.data.models.*
import com.dockhand.mobile.data.network.*
import com.dockhand.mobile.data.storage.PreferencesStore
import com.dockhand.mobile.data.storage.SecureCredentialStore
import kotlinx.coroutines.*
import java.util.UUID

class AppModel(
    val preferences: PreferencesStore,
    val credentials: SecureCredentialStore,
    private val scope: CoroutineScope
) {
    val iconStore = AppIconStore(scope)
    private var connectionRevision by mutableIntStateOf(0)
    private var environmentsLoadToken = UUID.randomUUID().toString()
    private var profileRefreshJob: Job? = null

    var serverProfiles by mutableStateOf<List<DockhandServerProfile>>(emptyList())
        private set
    var selectedProfileId by mutableStateOf<String?>(null)
        private set
    var token by mutableStateOf("")
        private set
    var customHeaders by mutableStateOf<List<DockhandCustomHeader>>(emptyList())
        private set
    var environments by mutableStateOf<List<DockhandEnvironment>>(emptyList())
        private set
    var selectedEnvironmentId by mutableStateOf<Int?>(null)
        private set
    var isLoadingEnvironments by mutableStateOf(false)
        private set
    var environmentError by mutableStateOf<String?>(null)
        private set
    var lastHealthStatus by mutableStateOf<String?>(null)
        private set
    var dashboardRefreshRevision by mutableIntStateOf(0)
        private set
    var showsServerPickerInHeader by mutableStateOf(preferences.showsServerPickerInHeader)
        private set

    init {
        val stored = preferences.serverProfiles
        val storedId = preferences.selectedProfileId
        val resolvedId = storedId?.takeIf { id -> stored.any { it.id == id } } ?: stored.firstOrNull()?.id
        if (storedId != resolvedId) {
            preferences.selectedProfileId = resolvedId
        }
        serverProfiles = stored
        selectedProfileId = resolvedId
        token = resolvedId?.let { credentials.readToken(it) }.orEmpty()
        customHeaders = resolvedId?.let { credentials.readCustomHeaders(it) }.orEmpty()
        selectedEnvironmentId = resolvedId?.let { preferences.selectedEnvironmentId(it) }
    }

    val selectedProfile: DockhandServerProfile?
        get() = serverProfiles.firstOrNull { it.id == selectedProfileId } ?: serverProfiles.firstOrNull()

    val selectedProfileName: String
        get() = selectedProfile?.name ?: "No server"

    val normalizedBaseUrl: String?
        get() = selectedProfile?.let { DockhandServerAddress.normalizedUrl(it.baseURL) }

    val selectedEnvironment: DockhandEnvironment?
        get() = environments.firstOrNull { it.id == selectedEnvironmentId } ?: environments.firstOrNull()

    val selectedEnvironmentName: String
        get() = selectedEnvironment?.name ?: "No environment"

    val connectionScope: DockhandConnectionScope
        get() = DockhandConnectionScope(
            profileId = selectedProfileId,
            environmentId = selectedEnvironmentId,
            revision = connectionRevision
        )

    val connectionScopeId: String
        get() = "${selectedProfileId ?: "none"}:${selectedEnvironmentId ?: -1}:$connectionRevision"

    val connectionLoadId: String
        get() = "$connectionScopeId:${selectedEnvironment?.id ?: -1}"

    fun service(baseUrl: String): DockhandService =
        DockhandService(baseUrl = baseUrl, token = token, customHeaders = customHeaders)

    fun isCurrentScope(scope: DockhandConnectionScope): Boolean = connectionScope == scope

    fun environment(forScope: DockhandConnectionScope): DockhandEnvironment? {
        if (forScope.profileId != selectedProfileId || forScope.revision != connectionRevision) return null
        return environments.firstOrNull { it.id == forScope.environmentId }
    }

    fun updateShowsServerPickerInHeader(show: Boolean) {
        showsServerPickerInHeader = show
        preferences.showsServerPickerInHeader = show
    }

    suspend fun bootstrap() {
        refreshEnvironments(forceEnvironmentReset = false)
    }

    fun saveServerProfile(
        profileId: String?,
        name: String,
        baseUrlText: String,
        tokenInput: String,
        headersInput: List<DockhandCustomHeader> = emptyList(),
        makeActive: Boolean = true
    ): Boolean {
        val cleanedName = name.trim()
        val cleanedUrl = baseUrlText.trim()
        val resolvedName = cleanedName.ifEmpty { cleanedUrl }
        val targetId = profileId ?: UUID.randomUUID().toString()
        val cleanToken = DockhandToken.normalized(tokenInput)
        val cleanHeaders = DockhandCustomHeaderValidator.sanitized(headersInput)
        val reconnect = selectedProfileId != targetId ||
            selectedProfile?.baseURL != cleanedUrl ||
            token != cleanToken ||
            customHeaders != cleanHeaders

        credentials.saveCredentials(targetId, cleanToken, cleanHeaders)
        val profile = DockhandServerProfile(id = targetId, name = resolvedName, baseURL = cleanedUrl)
        val updated = serverProfiles.toMutableList()
        val idx = updated.indexOfFirst { it.id == targetId }
        if (idx >= 0) {
            if (updated[idx].baseURL != profile.baseURL) {
                preferences.removeCachedDashboardSnapshots(targetId)
                preferences.removeSelectedEnvironmentId(targetId)
            }
            updated[idx] = profile
        } else {
            updated.add(profile)
        }
        serverProfiles = updated
        preferences.serverProfiles = updated

        if (reconnect && (makeActive || selectedProfileId == null || selectedProfileId == targetId)) {
            activateProfile(targetId)
            scheduleProfileRefresh(reset = true)
        }
        return true
    }

    suspend fun deleteServerProfile(profileId: String) {
        val updated = serverProfiles.filterNot { it.id == profileId }
        serverProfiles = updated
        preferences.serverProfiles = updated
        preferences.removeSelectedEnvironmentId(profileId)
        preferences.removeCachedDashboardSnapshots(profileId)
        credentials.deleteCredentials(profileId)
        if (selectedProfileId == profileId) {
            activateProfile(updated.firstOrNull()?.id)
            refreshEnvironments(forceEnvironmentReset = true)
        }
    }

    fun moveServer(fromIndex: Int, toIndex: Int) {
        if (fromIndex !in serverProfiles.indices || toIndex !in serverProfiles.indices || fromIndex == toIndex) return
        val updated = serverProfiles.toMutableList()
        val item = updated.removeAt(fromIndex)
        updated.add(toIndex, item)
        serverProfiles = updated
        preferences.serverProfiles = updated
    }

    suspend fun selectServerProfile(profileId: String, forceEnvironmentReset: Boolean = false) {
        if (selectedProfileId == profileId && !forceEnvironmentReset) return
        if (serverProfiles.none { it.id == profileId }) return
        activateProfile(profileId)
        refreshEnvironments(forceEnvironmentReset = true)
    }

    private fun activateProfile(profileId: String?) {
        profileRefreshJob?.cancel()
        profileRefreshJob = null
        connectionRevision++
        environmentsLoadToken = UUID.randomUUID().toString()
        selectedProfileId = profileId
        preferences.selectedProfileId = profileId
        token = profileId?.let { credentials.readToken(it) }.orEmpty()
        customHeaders = profileId?.let { credentials.readCustomHeaders(it) }.orEmpty()
        selectedEnvironmentId = profileId?.let { preferences.selectedEnvironmentId(it) }
        environments = emptyList()
        environmentError = null
        lastHealthStatus = null
    }

    private fun scheduleProfileRefresh(reset: Boolean) {
        profileRefreshJob?.cancel()
        profileRefreshJob = scope.launch {
            refreshEnvironments(forceEnvironmentReset = reset)
        }
    }

    suspend fun refreshEnvironments(forceEnvironmentReset: Boolean = false) {
        val loadToken = UUID.randomUUID().toString()
        environmentsLoadToken = loadToken
        val currentProfile = selectedProfile
        if (currentProfile == null) {
            isLoadingEnvironments = false
            environmentError = null
            environments = emptyList()
            lastHealthStatus = null
            return
        }
        val baseUrl = normalizedBaseUrl
        if (baseUrl == null) {
            isLoadingEnvironments = false
            environmentError = "Invalid Dockhand URL"
            environments = emptyList()
            lastHealthStatus = null
            return
        }

        isLoadingEnvironments = true
        environmentError = null

        try {
            val svc = service(baseUrl)
            val (health, loadedEnvs) = retryConnection {
                if (loadToken != environmentsLoadToken) throw CancellationException()
                val h = try {
                    svc.fetchHealthStatus()
                } catch (e: Throwable) {
                    if (e.isDockhandCancellation) throw e
                    throw DockhandConnectionStageError(DockhandConnectionStage.HEALTH, e)
                }
                if (loadToken != environmentsLoadToken) throw CancellationException()
                val envs = try {
                    svc.fetchEnvironments()
                } catch (e: Throwable) {
                    if (e.isDockhandCancellation) throw e
                    throw DockhandConnectionStageError(DockhandConnectionStage.ENVIRONMENTS, e)
                }
                h to envs
            }
            if (loadToken != environmentsLoadToken || selectedProfile?.id != currentProfile.id) return
            lastHealthStatus = health
            environments = loadedEnvs.sortedBy { it.name.lowercase() }

            val preferredId = if (forceEnvironmentReset) {
                preferences.selectedEnvironmentId(currentProfile.id) ?: selectedEnvironmentId
            } else {
                selectedEnvironmentId
            }
            selectedEnvironmentId = if (preferredId != null && environments.any { it.id == preferredId }) {
                preferredId
            } else {
                environments.firstOrNull()?.id
            }
            preferences.setSelectedEnvironmentId(selectedEnvironmentId, currentProfile.id)
        } catch (e: Throwable) {
            if (loadToken != environmentsLoadToken || selectedProfile?.id != currentProfile.id || e.isDockhandCancellation) return
            environmentError = e.dockhandUserFacingMessage
        } finally {
            if (loadToken == environmentsLoadToken) isLoadingEnvironments = false
        }
    }

    suspend fun recoverConnectionIfNeeded() {
        if (selectedProfile != null && !isLoadingEnvironments && (environmentError != null || environments.isEmpty())) {
            refreshEnvironments(forceEnvironmentReset = false)
        }
    }

    suspend fun testConnection(
        baseUrlText: String,
        tokenInput: String,
        headersInput: List<DockhandCustomHeader>
    ): Result<Int> {
        val baseUrl = DockhandServerAddress.normalizedUrl(baseUrlText)
            ?: return Result.failure(DockhandServiceError.Message("Invalid Dockhand URL"))
        val svc = DockhandService(baseUrl = baseUrl, token = tokenInput, customHeaders = headersInput)
        return try {
            withTimeout(20_000L) {
                try {
                    svc.fetchHealthStatus()
                } catch (e: Throwable) {
                    if (e.isDockhandCancellation) throw e
                    throw DockhandConnectionStageError(DockhandConnectionStage.HEALTH, e)
                }
                val count = try {
                    svc.fetchEnvironments().size
                } catch (e: Throwable) {
                    if (e.isDockhandCancellation) throw e
                    throw DockhandConnectionStageError(DockhandConnectionStage.ENVIRONMENTS, e)
                }
                Result.success(count)
            }
        } catch (e: Throwable) {
            Result.failure(e)
        }
    }

    fun selectEnvironment(environmentId: Int) {
        if (selectedEnvironmentId == environmentId) return
        selectedEnvironmentId = environmentId
        selectedProfile?.id?.let { preferences.setSelectedEnvironmentId(environmentId, it) }
    }

    fun requestDashboardRefresh() {
        dashboardRefreshRevision++
    }

    private suspend fun <T> retryConnection(attempts: Int = 3, block: suspend () -> T): T {
        var attempt = 1
        while (true) {
            try {
                return block()
            } catch (e: Throwable) {
                if (attempt >= attempts || e.isDockhandCancellation) throw e
                delay(attempt * 1000L)
                attempt++
            }
        }
    }
}
