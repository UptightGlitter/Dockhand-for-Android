package com.dockhand.mobile.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import com.dockhand.mobile.BuildConfig
import com.dockhand.mobile.data.models.*
import com.dockhand.mobile.data.network.*
import com.dockhand.mobile.state.AppLockDelay
import com.dockhand.mobile.state.AppLockManager
import com.dockhand.mobile.state.AppModel
import com.dockhand.mobile.ui.components.*
import com.dockhand.mobile.ui.theme.DockColors
import com.dockhand.mobile.ui.theme.DockTypography
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    appModel: AppModel,
    appLock: AppLockManager
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val activity = context as? FragmentActivity

    var hostDetails by remember { mutableStateOf<DashboardHostSnapshot?>(null) }
    var verifiedChangelog by remember { mutableStateOf<List<DockhandChangelogRelease>?>(null) }
    var loadingDetails by remember { mutableStateOf(false) }
    var detailsError by remember { mutableStateOf<String?>(null) }
    var detailsExpanded by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var showServerSwitcher by remember { mutableStateOf(false) }
    var editingProfileId by remember { mutableStateOf<Pair<Boolean, String?>>(false to null) }
    var showChangelogSheet by remember { mutableStateOf(false) }

    fun loadDetails() {
        val baseUrl = appModel.normalizedBaseUrl
        val envId = appModel.selectedEnvironment?.id
        if (baseUrl == null || envId == null) {
            hostDetails = null
            verifiedChangelog = null
            return
        }
        loadingDetails = true
        detailsError = null
        scope.launch {
            try {
                val svc = appModel.service(baseUrl)
                val res = svc.fetchDashboardHost(envId)
                hostDetails = res
                if (res.dockhand?.version == null) {
                    val cl = runCatching { svc.fetchDockhandChangelog(envId, null) }.getOrNull()
                    verifiedChangelog = cl
                    if (cl != null) {
                        hostDetails = res.copy(
                            dockhand = (res.dockhand ?: DashboardHostSnapshot.Dockhand()).copy(version = cl.firstOrNull()?.version)
                        )
                    }
                }
            } catch (e: Throwable) {
                detailsError = e.dockhandUserFacingMessage
            } finally {
                loadingDetails = false
            }
        }
    }

    LaunchedEffect(appModel.connectionLoadId) {
        loadDetails()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DockColors.Background)
    ) {
        DockLargeTopHeader(title = "Settings")

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Active server card
            DockCard {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    DockText("Active server", style = DockTypography.Headline, modifier = Modifier.weight(1f))
                    appModel.lastHealthStatus?.let { health ->
                        val ok = health.equals("ok", ignoreCase = true)
                        val badgeShape = RoundedCornerShape(6.dp)
                        Row(
                            modifier = Modifier
                                .clip(badgeShape)
                                .background(if (ok) DockColors.GreenTintBg else DockColors.InnerSurface)
                                .border(1.dp, if (ok) DockColors.Green.copy(alpha = 0.25f) else DockColors.Hairline, badgeShape)
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            DockIcon(Icons.Rounded.MonitorHeart, tint = if (ok) DockColors.Green else DockColors.TextSecondary, size = 13.dp)
                            DockText(
                                health.uppercase(),
                                style = DockTypography.Caption2,
                                color = if (ok) DockColors.Green else DockColors.TextSecondary
                            )
                        }
                    }
                    if (appModel.isLoadingEnvironments) {
                        Spacer(Modifier.width(8.dp))
                        DockSpinner(size = 16.dp)
                    }
                }

                Spacer(Modifier.height(12.dp))
                val profile = appModel.selectedProfile
                if (profile != null) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        val iconShape = RoundedCornerShape(9.dp)
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(iconShape)
                                .background(DockColors.InnerSurface)
                                .border(1.dp, DockColors.Hairline, iconShape),
                            contentAlignment = Alignment.Center
                        ) {
                            DockIcon(Icons.Rounded.Dns, tint = DockColors.Blue, size = 19.dp)
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            DockText(profile.name, style = DockTypography.Headline, maxLines = 1)
                            DockText(profile.baseURL, style = DockTypography.MonoSmall, maxLines = 1)
                            val version = hostDetails?.dockhand?.version
                            if (!version.isNullOrBlank()) {
                                val canOpenChangelog = DockhandChangelogRelease.supportsChangelog(version)
                                DockClickableSurface(
                                    onClick = { if (canOpenChangelog) showChangelogSheet = true },
                                    enabled = canOpenChangelog,
                                    shape = RoundedCornerShape(6.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        DockText(
                                            "Dockhand $version",
                                            style = DockTypography.Footnote,
                                            color = if (canOpenChangelog) DockColors.Blue else DockColors.TextSecondary
                                        )
                                        if (canOpenChangelog) {
                                            DockIcon(Icons.Rounded.ChevronRight, tint = DockColors.Blue, size = 14.dp)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(12.dp))

                    // Switch Server + Refresh row
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        DockClickableSurface(
                            onClick = { showServerSwitcher = true },
                            enabled = appModel.serverProfiles.isNotEmpty(),
                            shape = RoundedCornerShape(10.dp),
                            backgroundColor = DockColors.OrangeTintBg,
                            borderColor = DockColors.Orange.copy(alpha = 0.28f),
                            modifier = Modifier.weight(1f)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                DockIcon(Icons.Rounded.SwapHoriz, tint = DockColors.Orange, size = 20.dp)
                                Column(modifier = Modifier.weight(1f)) {
                                    DockText("Switch server", style = DockTypography.Caption)
                                    DockText(appModel.selectedProfileName, style = DockTypography.Subheadline.copy(fontWeight = FontWeight.SemiBold), maxLines = 1)
                                }
                                DockIcon(Icons.Rounded.KeyboardArrowDown, tint = DockColors.TextSecondary, size = 18.dp)
                            }
                        }

                        DockClickableSurface(
                            onClick = {
                                scope.launch {
                                    appModel.refreshEnvironments(forceEnvironmentReset = false)
                                    loadDetails()
                                    statusMessage = appModel.environmentError ?: "Active server refreshed"
                                }
                            },
                            shape = RoundedCornerShape(10.dp),
                            backgroundColor = DockColors.InnerSurface,
                            borderColor = DockColors.Hairline,
                            modifier = Modifier.size(width = 50.dp, height = 52.dp)
                        ) {
                            DockIcon(Icons.Rounded.Refresh, tint = DockColors.TextPrimary, size = 20.dp, modifier = Modifier.align(Alignment.Center))
                        }
                    }

                    Spacer(Modifier.height(12.dp))

                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        DockText("Show server picker in header", style = DockTypography.Subheadline, modifier = Modifier.weight(1f))
                        DockToggle(
                            checked = appModel.showsServerPickerInHeader,
                            onCheckedChange = { appModel.updateShowsServerPickerInHeader(it) }
                        )
                    }

                    Spacer(Modifier.height(12.dp))

                    // Expandable Server Details
                    val innerShape = RoundedCornerShape(10.dp)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(innerShape)
                            .background(DockColors.InnerSurface)
                            .border(1.dp, DockColors.Hairline, innerShape)
                            .padding(12.dp)
                    ) {
                        DockClickableSurface(
                            onClick = { detailsExpanded = !detailsExpanded },
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                DockIcon(Icons.Rounded.Info, tint = DockColors.TextSecondary, size = 18.dp)
                                Column(modifier = Modifier.weight(1f)) {
                                    DockText("Server details", style = DockTypography.Subheadline.copy(fontWeight = FontWeight.SemiBold))
                                    DockText("Dockhand, Docker and host information for the active environment.", style = DockTypography.Caption)
                                }
                                if (loadingDetails) DockSpinner(size = 14.dp)
                                DockIcon(
                                    if (detailsExpanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                                    tint = DockColors.TextSecondary,
                                    size = 18.dp
                                )
                            }
                        }

                        if (detailsExpanded) {
                            Spacer(Modifier.height(12.dp))
                            val host = hostDetails
                            if (host != null) {
                                val dhRows = listOfNotNull(
                                    host.dockhand?.version?.let { "Version" to it },
                                    host.dockhand?.build?.let { "Build" to it },
                                    host.dockhand?.commit?.let { "Commit" to it },
                                    host.dockhand?.runtime?.let { "Runtime" to it },
                                    host.dockhand?.database?.let { "Database" to it }
                                )
                                if (dhRows.isNotEmpty()) {
                                    DetailSectionGroup("DOCKHAND", dhRows)
                                    DockHairlineDivider(Modifier.padding(vertical = 10.dp))
                                }
                                DetailSectionGroup(
                                    "DOCKER",
                                    listOf(
                                        "Server" to host.docker.serverVersion,
                                        "Client" to host.docker.version,
                                        "API" to host.docker.apiVersion,
                                        "OS" to "${host.docker.os} / ${host.docker.arch}",
                                        "Kernel" to host.docker.kernelVersion,
                                        "Connection" to host.docker.connectionType.connectionTypeLabel
                                    )
                                )
                                DockHairlineDivider(Modifier.padding(vertical = 10.dp))
                                DetailSectionGroup(
                                    "HOST",
                                    listOf(
                                        "Name" to host.host.name,
                                        "CPU" to host.host.cpus.coresText(),
                                        "Memory" to host.host.memory.formatBytes(),
                                        "Storage" to host.host.storageDriver
                                    )
                                )
                            } else if (detailsError != null) {
                                DockText(detailsError!!, style = DockTypography.Footnote)
                            } else {
                                DockText("Select an environment to load server details.", style = DockTypography.Footnote)
                            }
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        DockIcon(Icons.Rounded.Dns, tint = DockColors.TextSecondary, size = 34.dp)
                        DockText("No server configured", style = DockTypography.Headline)
                        DockText("Add a Dockhand server to start switching environments.", style = DockTypography.Footnote)
                        DockPillButton(
                            text = "Add server",
                            icon = Icons.Rounded.Add,
                            onClick = { editingProfileId = true to null },
                            backgroundColor = DockColors.Blue,
                            contentColor = Color.White,
                            borderColor = Color.Transparent,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            // Server Library Card
            if (appModel.serverProfiles.isNotEmpty()) {
                DockCard {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            DockText("Server library", style = DockTypography.Headline)
                            DockText("Each server keeps its own details, token and selected environment.", style = DockTypography.Footnote)
                        }
                        Spacer(Modifier.width(10.dp))
                        DockCircleIconButton(
                            icon = Icons.Rounded.Add,
                            contentDescription = "Add server",
                            onClick = { editingProfileId = true to null }
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        appModel.serverProfiles.forEachIndexed { idx, prof ->
                            val isActive = appModel.selectedProfileId == prof.id
                            DockClickableSurface(
                                onClick = { editingProfileId = true to prof.id },
                                shape = RoundedCornerShape(10.dp),
                                backgroundColor = DockColors.InnerSurface,
                                borderColor = if (isActive) DockColors.Blue.copy(alpha = 0.40f) else DockColors.Hairline,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(DockColors.CardSurfaceElevated),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        DockIcon(
                                            Icons.Rounded.Dns,
                                            tint = if (isActive) DockColors.Blue else DockColors.TextSecondary,
                                            size = 17.dp
                                        )
                                    }
                                    Spacer(Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            DockText(prof.name, style = DockTypography.Headline, maxLines = 1)
                                            if (isActive) {
                                                Box(
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(5.dp))
                                                        .background(DockColors.BlueTintBg)
                                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                                ) {
                                                    DockText("ACTIVE", style = DockTypography.Caption2, color = DockColors.Blue)
                                                }
                                            }
                                        }
                                        DockText(prof.baseURL, style = DockTypography.MonoSmall, maxLines = 1)
                                        if (isActive) {
                                            DockText("Environment: ${appModel.selectedEnvironmentName}", style = DockTypography.Caption)
                                        }
                                    }
                                    if (appModel.serverProfiles.size > 1) {
                                        Column {
                                            if (idx > 0) {
                                                DockClickableSurface(onClick = { appModel.moveServer(idx, idx - 1) }, shape = RoundedCornerShape(6.dp)) {
                                                    DockIcon(Icons.Rounded.KeyboardArrowUp, tint = DockColors.TextSecondary, size = 18.dp)
                                                }
                                            }
                                            if (idx < appModel.serverProfiles.lastIndex) {
                                                DockClickableSurface(onClick = { appModel.moveServer(idx, idx + 1) }, shape = RoundedCornerShape(6.dp)) {
                                                    DockIcon(Icons.Rounded.KeyboardArrowDown, tint = DockColors.TextSecondary, size = 18.dp)
                                                }
                                            }
                                        }
                                        Spacer(Modifier.width(4.dp))
                                    }
                                    DockChevron()
                                }
                            }
                        }
                    }
                }
            }

            statusMessage?.let {
                DockStatusBanner(it, DockColors.TextSecondary, DockColors.CardSurface, Icons.Rounded.Info)
            }

            // App Lock Security Card
            DockCard {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DockIcon(Icons.Rounded.Lock, tint = DockColors.Blue, size = 18.dp)
                    DockText("App Lock", style = DockTypography.Headline)
                }
                Spacer(Modifier.height(12.dp))
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        DockText("Require authentication", style = DockTypography.Body)
                        DockText("Lock Dockhand with biometrics or device passcode", style = DockTypography.Caption)
                    }
                    DockToggle(
                        checked = appLock.isEnabled,
                        onCheckedChange = { enabled -> scope.launch { appLock.setEnabled(activity, enabled) } }
                    )
                }
                if (appLock.isEnabled) {
                    Spacer(Modifier.height(12.dp))
                    DockText("Lock after leaving app", style = DockTypography.Caption)
                    Spacer(Modifier.height(8.dp))
                    DockSegmentedControl(
                        options = AppLockDelay.entries,
                        selected = appLock.delay,
                        label = { it.title },
                        onSelect = { newDelay -> scope.launch { appLock.setDelay(activity, newDelay) } }
                    )
                }
                DockHairlineDivider(Modifier.padding(vertical = 12.dp))
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        DockText("Protect sensitive actions", style = DockTypography.Body)
                        DockText("Authenticate before opening shells, deleting, bringing stacks down, or pruning", style = DockTypography.Caption)
                    }
                    DockToggle(
                        checked = appLock.protectsSensitiveActions,
                        onCheckedChange = { enabled -> scope.launch { appLock.setProtectsSensitiveActions(activity, enabled) } }
                    )
                }
                appLock.settingsError?.let { err ->
                    Spacer(Modifier.height(10.dp))
                    DockText(err, style = DockTypography.Caption, color = DockColors.Red)
                }
            }

            // About Card
            DockCard {
                DockText("About", style = DockTypography.Headline)
                Spacer(Modifier.height(10.dp))
                AboutRow("Version", Icons.Rounded.Info, "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})", null)
                Spacer(Modifier.height(8.dp))
                AboutRow("Dockhand Project", Icons.Rounded.Code, null) {
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/Finsys/dockhand"))) }
                }
                Spacer(Modifier.height(8.dp))
                AboutRow("Original iOS Client", Icons.AutoMirrored.Rounded.OpenInNew, null) {
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/garanda21/dockhand_ios"))) }
                }
                Spacer(Modifier.height(10.dp))
                DockText(
                    "Independent open-source Android client for Dockhand.",
                    style = DockTypography.Caption,
                    color = DockColors.TextSecondary
                )
            }
        }
    }

    if (showServerSwitcher) {
        DockActionMenuSheet(title = "Switch Server", onDismiss = { showServerSwitcher = false }) {
            appModel.serverProfiles.forEachIndexed { idx, prof ->
                if (idx > 0) DockHairlineDivider(startIndent = 18.dp)
                DockMenuItem(
                    title = prof.name,
                    subtitle = prof.baseURL,
                    icon = Icons.Rounded.Dns,
                    selected = appModel.selectedProfileId == prof.id,
                    onClick = {
                        showServerSwitcher = false
                        scope.launch {
                            appModel.selectServerProfile(prof.id, forceEnvironmentReset = true)
                            statusMessage = appModel.environmentError ?: "Server changed"
                        }
                    }
                )
            }
        }
    }

    if (editingProfileId.first) {
        ServerProfileEditorSheet(
            appModel = appModel,
            profileId = editingProfileId.second,
            onDismiss = { editingProfileId = false to null }
        )
    }

    if (showChangelogSheet) {
        DockhandChangelogSheet(
            appModel = appModel,
            serverName = appModel.selectedProfileName,
            serverVersion = hostDetails?.dockhand?.version,
            initialReleases = verifiedChangelog,
            onDismiss = { showChangelogSheet = false }
        )
    }
}

@Composable
private fun DetailSectionGroup(title: String, rows: List<Pair<String, String>>) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        DockText(title, style = DockTypography.Caption2, color = DockColors.TextSecondary)
        rows.forEach { (k, v) ->
            Row(modifier = Modifier.fillMaxWidth()) {
                DockText(k, style = DockTypography.Footnote, modifier = Modifier.weight(1f))
                DockText(v, style = DockTypography.Footnote.copy(fontWeight = FontWeight.Medium), color = DockColors.TextPrimary)
            }
        }
    }
}

@Composable
private fun AboutRow(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    trailingText: String?,
    onClick: (() -> Unit)?
) {
    val content: @Composable () -> Unit = {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            DockIcon(icon, tint = DockColors.TextSecondary, size = 18.dp)
            Spacer(Modifier.width(12.dp))
            DockText(title, style = DockTypography.Subheadline, modifier = Modifier.weight(1f))
            if (trailingText != null) {
                DockText(trailingText, style = DockTypography.MonoSmall)
            } else {
                DockIcon(Icons.Rounded.NorthEast, tint = DockColors.TextSecondary, size = 16.dp)
            }
        }
    }
    if (onClick != null) {
        DockClickableSurface(
            onClick = onClick,
            shape = RoundedCornerShape(10.dp),
            backgroundColor = DockColors.InnerSurface,
            borderColor = DockColors.Hairline,
            modifier = Modifier.fillMaxWidth()
        ) { content() }
    } else {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(DockColors.InnerSurface)
                .border(1.dp, DockColors.Hairline, RoundedCornerShape(10.dp))
        ) { content() }
    }
}

@Composable
private fun ServerProfileEditorSheet(
    appModel: AppModel,
    profileId: String?,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val existing = remember(profileId) {
        profileId?.let { id -> appModel.serverProfiles.firstOrNull { it.id == id } }
    }

    var name by remember { mutableStateOf(existing?.name.orEmpty()) }
    var baseUrl by remember { mutableStateOf(existing?.baseURL ?: "http://") }
    var token by remember {
        mutableStateOf(existing?.let { appModel.credentials.readToken(it.id) }.orEmpty())
    }
    var revealToken by remember { mutableStateOf(false) }
    var headers by remember {
        mutableStateOf(existing?.let { appModel.credentials.readCustomHeaders(it.id) }.orEmpty())
    }
    var isTesting by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showPresetMenu by remember { mutableStateOf(false) }

    val headerIssues = remember(headers) { DockhandCustomHeaderValidator.issues(headers) }
    val urlValid = DockhandServerAddress.normalizedUrl(baseUrl) != null
    val canSave = urlValid && headerIssues.isEmpty()

    DockSheetDialog(
        title = if (existing == null) "Add Server" else existing.name,
        onDismiss = onDismiss,
        leadingText = "Cancel",
        onLeading = onDismiss,
        trailingText = "Save",
        trailingEnabled = canSave && !isTesting,
        onTrailing = {
            if (appModel.saveServerProfile(existing?.id, name, baseUrl, token, headers, makeActive = true)) {
                onDismiss()
            }
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            DockCard {
                DockText("Server Connection", style = DockTypography.Headline)
                Spacer(Modifier.height(12.dp))
                DockTextField(value = name, onValueChange = { name = it }, label = "Display name", placeholder = "Homelab")
                Spacer(Modifier.height(12.dp))
                DockTextField(value = baseUrl, onValueChange = { baseUrl = it }, label = "Dockhand URL", placeholder = "http://192.168.1.10:3000")
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DockTextField(
                        value = token,
                        onValueChange = { token = it },
                        label = "API token (optional)",
                        placeholder = "dh_...",
                        visualTransformation = if (revealToken) VisualTransformation.None else PasswordVisualTransformation(),
                        modifier = Modifier.weight(1f)
                    )
                    DockCircleIconButton(
                        icon = if (revealToken) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        contentDescription = "Toggle token visibility",
                        onClick = { revealToken = !revealToken }
                    )
                }
                Spacer(Modifier.height(10.dp))
                DockText(
                    "Leave token blank if authentication is disabled on your Dockhand instance. Stored encrypted in Android Keystore.",
                    style = DockTypography.Caption
                )
            }

            // Custom Headers Card
            DockCard {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        DockText("Custom headers", style = DockTypography.Headline)
                        DockText("For reverse proxies like Pangolin or Cloudflare Access.", style = DockTypography.Caption)
                    }
                    DockCircleIconButton(
                        icon = Icons.Rounded.Add,
                        contentDescription = "Add custom header",
                        enabled = headers.size < DockhandCustomHeaderValidator.MAXIMUM_HEADER_COUNT,
                        onClick = { headers = headers + DockhandCustomHeader() },
                        size = 36.dp
                    )
                }
                Spacer(Modifier.height(10.dp))
                DockPillButton(
                    text = "Add reverse proxy preset",
                    icon = Icons.Rounded.Security,
                    onClick = { showPresetMenu = true },
                    modifier = Modifier.fillMaxWidth().height(40.dp)
                )

                if (headers.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        headers.forEach { header ->
                            val issue = headerIssues[header.id]
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(DockColors.CardSurfaceElevated)
                                    .border(1.dp, if (issue != null) DockColors.Red.copy(alpha = 0.4f) else DockColors.Hairline, RoundedCornerShape(10.dp))
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    DockTextField(
                                        value = header.name,
                                        onValueChange = { n ->
                                            headers = headers.map { if (it.id == header.id) it.copy(name = n) else it }
                                        },
                                        placeholder = "Header name",
                                        modifier = Modifier.weight(1f)
                                    )
                                    DockCircleIconButton(
                                        icon = Icons.Rounded.DeleteOutline,
                                        contentDescription = "Remove header",
                                        tint = DockColors.Red,
                                        size = 34.dp,
                                        onClick = { headers = headers.filterNot { it.id == header.id } }
                                    )
                                }
                                DockTextField(
                                    value = header.value,
                                    onValueChange = { v ->
                                        headers = headers.map { if (it.id == header.id) it.copy(value = v) else it }
                                    },
                                    placeholder = "Header value",
                                    visualTransformation = PasswordVisualTransformation()
                                )
                                if (issue != null) {
                                    DockText(issue.message, style = DockTypography.Caption, color = DockColors.Red)
                                }
                            }
                        }
                    }
                }
            }

            // Test Connection
            DockPillButton(
                text = if (isTesting) "Testing connection…" else "Test connection",
                icon = Icons.Rounded.WifiTethering,
                isLoading = isTesting,
                enabled = urlValid && headerIssues.isEmpty() && !isTesting,
                onClick = {
                    isTesting = true
                    testResult = null
                    scope.launch {
                        val res = appModel.testConnection(baseUrl, token, headers)
                        testResult = res.fold(
                            onSuccess = { count -> true to "Connected · $count environment${if (count == 1) "" else "s"} found" },
                            onFailure = { e -> false to e.dockhandUserFacingMessage }
                        )
                        isTesting = false
                    }
                },
                backgroundColor = DockColors.InnerSurface,
                modifier = Modifier.fillMaxWidth()
            )

            testResult?.let { (ok, msg) ->
                DockStatusBanner(
                    text = msg,
                    tint = if (ok) DockColors.Green else DockColors.Red,
                    backgroundColor = if (ok) DockColors.GreenTintBg else DockColors.RedTintBg,
                    icon = if (ok) Icons.Rounded.CheckCircle else Icons.Rounded.Warning
                )
            }

            if (existing != null) {
                DockPillButton(
                    text = "Delete server",
                    icon = Icons.Rounded.DeleteOutline,
                    onClick = { showDeleteConfirm = true },
                    backgroundColor = DockColors.DestructiveSurface,
                    contentColor = DockColors.Red,
                    borderColor = DockColors.Red.copy(alpha = 0.25f),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }

    if (showPresetMenu) {
        DockActionMenuSheet(title = "Reverse Proxy Presets", onDismiss = { showPresetMenu = false }) {
            DockhandCustomHeaderPreset.entries.forEach { preset ->
                DockMenuItem(
                    title = preset.displayName,
                    subtitle = preset.headerNames.joinToString(", "),
                    icon = Icons.Rounded.Security,
                    onClick = {
                        val existingNames = headers.map { it.normalizedName.lowercase() }.toSet()
                        val toAdd = preset.makeHeaders().filter { it.normalizedName.lowercase() !in existingNames }
                        headers = (headers + toAdd).take(DockhandCustomHeaderValidator.MAXIMUM_HEADER_COUNT)
                        showPresetMenu = false
                    }
                )
            }
        }
    }

    if (showDeleteConfirm && existing != null) {
        DockConfirmDialog(
            title = "Delete ${existing.name}?",
            message = "This removes the server profile and its saved token and custom headers from this device.",
            confirmTitle = "Delete server",
            isDestructive = true,
            onConfirm = {
                showDeleteConfirm = false
                scope.launch {
                    appModel.deleteServerProfile(existing.id)
                    onDismiss()
                }
            },
            onDismiss = { showDeleteConfirm = false }
        )
    }
}

@Composable
private fun DockhandChangelogSheet(
    appModel: AppModel,
    serverName: String,
    serverVersion: String?,
    initialReleases: List<DockhandChangelogRelease>?,
    onDismiss: () -> Unit
) {
    var releases by remember { mutableStateOf(initialReleases) }
    var loading by remember { mutableStateOf(initialReleases == null) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        if (releases != null) return@LaunchedEffect
        val baseUrl = appModel.normalizedBaseUrl ?: return@LaunchedEffect
        val envId = appModel.selectedEnvironment?.id ?: return@LaunchedEffect
        try {
            releases = appModel.service(baseUrl).fetchDockhandChangelog(envId, serverVersion)
        } catch (e: Throwable) {
            error = e.dockhandUserFacingMessage
        } finally {
            loading = false
        }
    }

    DockSheetDialog(title = "$serverName Changelog", onDismiss = onDismiss) {
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (loading) {
                Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { DockSpinner() }
            } else if (error != null) {
                DockStatusBanner(error!!, DockColors.Red, DockColors.RedTintBg, Icons.Rounded.Warning)
            } else {
                releases.orEmpty().forEach { rel ->
                    DockCard {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            DockText("v${rel.version.removePrefix("v")}", style = DockTypography.Headline, modifier = Modifier.weight(1f))
                            rel.date?.let { DockText(it, style = DockTypography.Caption) }
                        }
                        Spacer(Modifier.height(8.dp))
                        rel.changes.forEach { ch ->
                            DockText("• ${ch.text}", style = DockTypography.Footnote, color = DockColors.TextPrimary)
                            Spacer(Modifier.height(4.dp))
                        }
                    }
                }
            }
        }
    }
}
