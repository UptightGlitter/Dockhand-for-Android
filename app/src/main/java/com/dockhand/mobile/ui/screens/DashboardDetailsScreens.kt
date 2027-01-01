package com.dockhand.mobile.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.dockhand.mobile.data.models.*
import com.dockhand.mobile.state.AppModel
import com.dockhand.mobile.state.DashboardResourceDetailStore
import com.dockhand.mobile.ui.components.*
import com.dockhand.mobile.ui.theme.DockColors
import com.dockhand.mobile.ui.theme.DockTypography
import kotlinx.coroutines.launch

@Composable
fun DashboardUpdatesDetailScreen(
    appModel: AppModel,
    onBack: () -> Unit
) {
    val store = remember { DashboardResourceDetailStore() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var updatesToConfirm by remember { mutableStateOf<List<PendingContainerUpdate>>(emptyList()) }
    var releaseNotesTarget by remember { mutableStateOf<Pair<String, ContainerReleaseNotes>?>(null) }

    LaunchedEffect(appModel.connectionLoadId) {
        store.loadUpdates(appModel)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DockColors.Background)
    ) {
        DockDetailTopBar(
            title = "Available Updates",
            onBack = onBack,
            trailing = {
                DockCircleIconButton(
                    icon = Icons.Rounded.Refresh,
                    contentDescription = "Refresh",
                    onClick = { scope.launch { store.loadUpdates(appModel) } }
                )
            }
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            EnvironmentHeaderBar(appModel)

            if (store.isUpdatingContainers) {
                DockCard(backgroundColor = DockColors.BlueTintBg, borderColor = DockColors.Blue.copy(alpha = 0.25f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        DockSpinner(size = 18.dp, color = DockColors.Blue)
                        DockText(store.containerUpdateMessage, style = DockTypography.Headline)
                    }
                    if (store.updatingContainerIds.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        val progress = store.completedUpdateIds.size.toFloat() / store.updatingContainerIds.size.toFloat()
                        DockProgressBar(progress = progress, tint = DockColors.Blue)
                        Spacer(Modifier.height(6.dp))
                        DockText(
                            "${store.completedUpdateIds.size} of ${store.updatingContainerIds.size} containers processed",
                            style = DockTypography.Caption
                        )
                    }
                    if (store.containerUpdateOutput.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        DockText(
                            store.containerUpdateOutput.takeLast(8).joinToString("\n"),
                            style = DockTypography.MonoSmall
                        )
                    }
                }
            }

            store.error?.let {
                DockStatusBanner(it, DockColors.Red, DockColors.RedTintBg, Icons.Rounded.Warning)
            }
            store.operationMessage?.let {
                DockStatusBanner(it, DockColors.Green, DockColors.GreenTintBg, Icons.Rounded.CheckCircle)
            }

            DockCard {
                DockPillButton(
                    text = if (store.isCheckingUpdates) "Checking for updates…" else "Check for updates",
                    icon = Icons.Rounded.Refresh,
                    isLoading = store.isCheckingUpdates,
                    enabled = !store.isCheckingUpdates && !store.isUpdatingContainers,
                    onClick = { scope.launch { store.checkForUpdates(appModel) } },
                    backgroundColor = DockColors.InnerSurface,
                    modifier = Modifier.fillMaxWidth()
                )
                if (store.isCheckingUpdates && store.updateCheckProgress != null) {
                    Spacer(Modifier.height(10.dp))
                    DockProgressBar(progress = store.updateCheckProgress ?: 0f, tint = DockColors.Blue)
                }
                if (store.pendingUpdates.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    DockPillButton(
                        text = "Update all containers (${store.pendingUpdates.size})",
                        icon = Icons.Rounded.ArrowCircleUp,
                        enabled = !store.isCheckingUpdates && !store.isUpdatingContainers,
                        onClick = { updatesToConfirm = store.pendingUpdates },
                        backgroundColor = DockColors.Blue,
                        contentColor = Color.White,
                        borderColor = Color.Transparent,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            DockGroupedSection(title = "Pending updates") {
                when {
                    store.isLoading && store.pendingUpdates.isEmpty() -> {
                        Row(
                            modifier = Modifier.padding(20.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            DockSpinner(size = 18.dp)
                            DockText("Loading pending updates…", color = DockColors.TextSecondary)
                        }
                    }
                    store.pendingUpdates.isEmpty() && store.error == null -> {
                        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            DockText(
                                if (store.lastCheckFoundNoUpdates) "No updates found" else "No recorded updates",
                                style = DockTypography.Headline
                            )
                            DockText(
                                if (store.lastCheckFoundNoUpdates) {
                                    "No updates were found in the last check for this environment."
                                } else {
                                    "Run Check for updates to look for newer images."
                                },
                                style = DockTypography.Footnote
                            )
                        }
                    }
                    else -> {
                        store.pendingUpdates.forEachIndexed { idx, update ->
                            if (idx > 0) DockHairlineDivider(startIndent = 16.dp)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                DockContainerIcon(
                                    image = update.currentImage,
                                    name = update.containerName,
                                    appModel = appModel,
                                    size = 28.dp
                                )
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    DockText(update.containerName, style = DockTypography.Headline)
                                    DockText(update.currentImage, style = DockTypography.Footnote, maxLines = 2)
                                    val stackNames = store.stackNames(update.containerId)
                                    DockText(
                                        if (stackNames.isEmpty()) "Standalone container" else stackNames.joinToString(", "),
                                        style = DockTypography.Caption
                                    )
                                    if (DockhandChangelogRelease.supportsContainerNotes(store.serverVersion)) {
                                        DockClickableSurface(
                                            onClick = {
                                                val baseUrl = appModel.normalizedBaseUrl ?: return@DockClickableSurface
                                                val envId = appModel.selectedEnvironment?.id ?: return@DockClickableSurface
                                                scope.launch {
                                                    runCatching {
                                                        appModel.service(baseUrl).fetchContainerReleaseNotes(update, envId, store.serverVersion)
                                                    }.onSuccess { notes ->
                                                        if (notes.hasContent) {
                                                            releaseNotesTarget = update.containerName to notes
                                                        }
                                                    }
                                                }
                                            },
                                            shape = RoundedCornerShape(8.dp)
                                        ) {
                                            DockText(
                                                "View changes",
                                                style = DockTypography.Caption.copy(fontWeight = FontWeight.SemiBold),
                                                color = DockColors.Blue,
                                                modifier = Modifier.padding(vertical = 3.dp)
                                            )
                                        }
                                    }
                                }
                                Spacer(Modifier.width(10.dp))
                                if (update.containerId in store.updatingContainerIds) {
                                    DockSpinner(size = 22.dp, color = DockColors.Blue)
                                } else {
                                    DockCircleIconButton(
                                        icon = Icons.Rounded.ArrowCircleUp,
                                        contentDescription = "Update ${update.containerName}",
                                        tint = DockColors.Blue,
                                        enabled = !store.isCheckingUpdates && !store.isUpdatingContainers,
                                        onClick = { updatesToConfirm = listOf(update) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (updatesToConfirm.isNotEmpty()) {
        DockConfirmDialog(
            title = "Update containers?",
            message = "Dockhand will pull the latest images and recreate the selected containers while preserving their configuration.",
            confirmTitle = "Update ${updatesToConfirm.size} container${if (updatesToConfirm.size == 1) "" else "s"}",
            isDestructive = false,
            onConfirm = {
                val batch = updatesToConfirm
                updatesToConfirm = emptyList()
                scope.launch { store.updateContainers(batch, appModel) }
            },
            onDismiss = { updatesToConfirm = emptyList() }
        )
    }

    releaseNotesTarget?.let { (name, notes) ->
        DockSheetDialog(
            title = name,
            onDismiss = { releaseNotesTarget = null }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                notes.changelogUrl?.let { url ->
                    DockPillButton(
                        text = "Open changelog",
                        icon = Icons.AutoMirrored.Rounded.OpenInNew,
                        onClick = {
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                        },
                        backgroundColor = DockColors.Blue,
                        contentColor = Color.White,
                        borderColor = Color.Transparent,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (notes.notes.isEmpty()) {
                    DockCard {
                        DockText(
                            "Release notes could not be loaded inline. Use Open changelog above.",
                            style = DockTypography.Footnote
                        )
                    }
                } else {
                    notes.notes.forEach { note ->
                        DockCard {
                            DockText(note.name ?: note.version, style = DockTypography.Headline)
                            if (!note.body.isNullOrBlank()) {
                                Spacer(Modifier.height(8.dp))
                                DockText(note.body, style = DockTypography.Footnote, color = DockColors.TextPrimary)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DashboardVolumesDetailScreen(appModel: AppModel, onBack: () -> Unit) {
    val store = remember { DashboardResourceDetailStore() }
    val scope = rememberCoroutineScope()
    LaunchedEffect(appModel.connectionScopeId) { store.loadVolumes(appModel) }

    Column(modifier = Modifier.fillMaxSize().background(DockColors.Background)) {
        DockDetailTopBar(
            title = "Volumes",
            onBack = onBack,
            trailing = {
                DockCircleIconButton(Icons.Rounded.Refresh, "Refresh", onClick = {
                    scope.launch { store.loadVolumes(appModel) }
                })
            }
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            EnvironmentHeaderBar(appModel)
            store.error?.let { DockStatusBanner(it, DockColors.Red, DockColors.RedTintBg, Icons.Rounded.Warning) }
            DockGroupedSection(title = "Volumes") {
                when {
                    store.isLoading && store.volumes.isEmpty() -> {
                        Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                            DockSpinner()
                        }
                    }
                    store.volumes.isEmpty() -> {
                        DockText("No volumes", color = DockColors.TextSecondary, modifier = Modifier.padding(20.dp))
                    }
                    else -> {
                        store.volumes.forEachIndexed { idx, volume ->
                            if (idx > 0) DockHairlineDivider(startIndent = 16.dp)
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                DockText(volume.name, style = DockTypography.Headline)
                                DockText("${volume.driver} · ${volume.scope}", style = DockTypography.Caption)
                                if (volume.usedBy.isEmpty()) {
                                    DockText("Not attached to a container", style = DockTypography.Footnote)
                                } else {
                                    volume.usedBy.forEach { usage ->
                                        DockText("• ${usage.containerName}", style = DockTypography.Subheadline)
                                        val stacks = store.stackNames(usage.containerId)
                                        if (stacks.isNotEmpty()) {
                                            DockText(
                                                "  Stack: ${stacks.joinToString(", ")}",
                                                style = DockTypography.Caption
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DashboardNetworksDetailScreen(appModel: AppModel, onBack: () -> Unit) {
    val store = remember { DashboardResourceDetailStore() }
    val scope = rememberCoroutineScope()
    LaunchedEffect(appModel.connectionScopeId) { store.loadNetworks(appModel) }

    Column(modifier = Modifier.fillMaxSize().background(DockColors.Background)) {
        DockDetailTopBar(
            title = "Networks",
            onBack = onBack,
            trailing = {
                DockCircleIconButton(Icons.Rounded.Refresh, "Refresh", onClick = {
                    scope.launch { store.loadNetworks(appModel) }
                })
            }
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            EnvironmentHeaderBar(appModel)
            store.error?.let { DockStatusBanner(it, DockColors.Red, DockColors.RedTintBg, Icons.Rounded.Warning) }
            DockGroupedSection(title = "Networks") {
                when {
                    store.isLoading && store.networks.isEmpty() -> {
                        Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                            DockSpinner()
                        }
                    }
                    store.networks.isEmpty() -> {
                        DockText("No networks", color = DockColors.TextSecondary, modifier = Modifier.padding(20.dp))
                    }
                    else -> {
                        store.networks.forEachIndexed { idx, net ->
                            if (idx > 0) DockHairlineDivider(startIndent = 16.dp)
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                DockText(net.name, style = DockTypography.Headline)
                                DockText(
                                    buildString {
                                        append("${net.driver} · ${net.scope}")
                                        if (net.isInternal) append(" · Internal")
                                    },
                                    style = DockTypography.Caption
                                )
                                if (net.subnets.isNotEmpty()) {
                                    DockText(net.subnets.joinToString(", "), style = DockTypography.MonoSmall)
                                }
                                if (net.containers.isEmpty()) {
                                    DockText("No connected containers", style = DockTypography.Footnote)
                                } else {
                                    net.containers.forEach { usage ->
                                        Row(modifier = Modifier.fillMaxWidth()) {
                                            DockText(usage.containerName, style = DockTypography.Subheadline, modifier = Modifier.weight(1f))
                                            if (usage.ipv4Address.isNotEmpty()) {
                                                DockText(usage.ipv4Address, style = DockTypography.MonoSmall)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DashboardEventsDetailScreen(appModel: AppModel, onBack: () -> Unit) {
    val store = remember { DashboardResourceDetailStore() }
    val scope = rememberCoroutineScope()
    LaunchedEffect(appModel.connectionScopeId) { store.loadActivity(appModel) }

    Column(modifier = Modifier.fillMaxSize().background(DockColors.Background)) {
        DockDetailTopBar(
            title = "Activity",
            onBack = onBack,
            trailing = {
                DockCircleIconButton(Icons.Rounded.Refresh, "Refresh", onClick = {
                    scope.launch { store.loadActivity(appModel) }
                })
            }
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            EnvironmentHeaderBar(appModel)
            store.error?.let { DockStatusBanner(it, DockColors.Red, DockColors.RedTintBg, Icons.Rounded.Warning) }
            DockGroupedSection(title = "${store.activity.events.size} recent · ${store.activity.total} total") {
                when {
                    store.isLoading && store.activity.events.isEmpty() -> {
                        Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                            DockSpinner()
                        }
                    }
                    store.activity.events.isEmpty() -> {
                        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            DockText("No activity", style = DockTypography.Headline)
                            DockText(
                                "Enable activity collection for this environment to record container events.",
                                style = DockTypography.Footnote
                            )
                        }
                    }
                    else -> {
                        store.activity.events.forEachIndexed { idx, ev ->
                            if (idx > 0) DockHairlineDivider(startIndent = 16.dp)
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    DockText(
                                        ev.action.replace('_', ' ').replaceFirstChar { it.uppercase() },
                                        style = DockTypography.Headline,
                                        modifier = Modifier.weight(1f)
                                    )
                                    DockText(ev.timestamp.formatIsoTimestamp(), style = DockTypography.Caption)
                                }
                                DockText(ev.containerName ?: "Unknown container", style = DockTypography.Subheadline)
                                if (!ev.image.isNullOrBlank()) {
                                    DockText(ev.image, style = DockTypography.Footnote, maxLines = 2)
                                }
                                val stackNames = store.stackNames(ev.containerId)
                                if (stackNames.isNotEmpty()) {
                                    DockText(stackNames.joinToString(", "), style = DockTypography.Caption)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
