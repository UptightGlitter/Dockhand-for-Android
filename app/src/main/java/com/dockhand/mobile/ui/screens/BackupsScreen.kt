package com.dockhand.mobile.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.dockhand.mobile.data.models.*
import com.dockhand.mobile.data.network.dockhandUserFacingMessage
import com.dockhand.mobile.state.AppModel
import com.dockhand.mobile.state.BackupRunState
import com.dockhand.mobile.state.BackupsStore
import com.dockhand.mobile.ui.components.*
import com.dockhand.mobile.ui.theme.DockColors
import com.dockhand.mobile.ui.theme.DockTypography
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

@Composable
fun BackupsScreen(
    appModel: AppModel,
    store: BackupsStore,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var configToConfirm by remember { mutableStateOf<BackupConfigSnapshot?>(null) }
    var showDestinations by remember { mutableStateOf(false) }
    var selectedConfigId by remember { mutableStateOf<Int?>(null) }

    LaunchedEffect(appModel.connectionScopeId) {
        store.load(appModel)
    }

    if (showDestinations) {
        BackupDestinationsScreen(appModel, store, onBack = { showDestinations = false })
        return
    }

    selectedConfigId?.let { cfgId ->
        BackupConfigDetailScreen(appModel, store, cfgId, onBack = { selectedConfigId = null })
        return
    }

    Column(modifier = Modifier.fillMaxSize().background(DockColors.Background)) {
        DockDetailTopBar(
            title = "Backups",
            onBack = onBack,
            trailing = {
                DockCircleIconButton(Icons.Rounded.Refresh, "Refresh", onClick = {
                    scope.launch { store.load(appModel) }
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
            store.actionMessage?.let { DockStatusBanner(it, DockColors.Green, DockColors.GreenTintBg, Icons.Rounded.CheckCircle) }

            if (store.isAvailable == true && store.destinations.isNotEmpty()) {
                val unreachable = store.destinations.count { d ->
                    val s = d.lastTestStatus?.lowercase().orEmpty()
                    s.isNotEmpty() && s != "success"
                }
                DockClickableSurface(
                    onClick = { showDestinations = true },
                    shape = RoundedCornerShape(12.dp),
                    backgroundColor = DockColors.CardSurface,
                    borderColor = DockColors.Hairline,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        DockIcon(Icons.Rounded.CloudQueue, tint = DockColors.Blue, size = 20.dp)
                        Spacer(Modifier.width(12.dp))
                        DockText("Destinations", style = DockTypography.Headline, modifier = Modifier.weight(1f))
                        if (unreachable > 0) {
                            DockText("$unreachable unreachable", style = DockTypography.Caption, color = DockColors.Red)
                            Spacer(Modifier.width(8.dp))
                        }
                        DockText(store.destinations.size.toString(), color = DockColors.TextSecondary)
                        Spacer(Modifier.width(6.dp))
                        DockChevron()
                    }
                }
            }

            DockGroupedSection(
                title = "Schedules",
                footer = if (store.isAvailable == true) "Destinations, schedules and restores are managed in the Dockhand web UI." else null
            ) {
                when {
                    store.isLoading && store.configs.isEmpty() -> {
                        Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { DockSpinner() }
                    }
                    store.isAvailable == false -> {
                        DockText(
                            "Backups are not enabled on this Dockhand server. Set FEAT_BACKUPS_ENABLED=true on the Dockhand container to turn them on.",
                            style = DockTypography.Footnote,
                            modifier = Modifier.padding(18.dp)
                        )
                    }
                    store.configs.isEmpty() -> {
                        DockText(
                            "No backup schedules in this environment. Create them in the Dockhand web UI.",
                            style = DockTypography.Footnote,
                            modifier = Modifier.padding(18.dp)
                        )
                    }
                    else -> {
                        store.configs.forEachIndexed { idx, config ->
                            if (idx > 0) DockHairlineDivider(startIndent = 16.dp)
                            val isRunning = store.runningConfigId == config.id
                            val runState = BackupRunState.fromRaw(config.lastBackupStatus)
                            val destName = store.destination(config.destinationId)?.name ?: "Unknown destination"
                            DockClickableSurface(
                                onClick = { selectedConfigId = config.id },
                                shape = RoundedCornerShape(0.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                        DockText(config.targetName, style = DockTypography.Headline)
                                        if (isRunning) {
                                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                DockSpinner(size = 14.dp, color = DockColors.Blue)
                                                DockText(store.runSteps.lastOrNull() ?: "Running…", style = DockTypography.Footnote)
                                            }
                                        } else {
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                DockText(
                                                    runState.title,
                                                    style = DockTypography.Caption.copy(fontWeight = FontWeight.SemiBold),
                                                    color = backupStateColor(runState)
                                                )
                                                config.lastBackupAt?.let {
                                                    DockText(it.formatIsoTimestamp(), style = DockTypography.Caption)
                                                }
                                                if (!config.enabled) {
                                                    DockText("Paused", style = DockTypography.Caption, color = DockColors.Orange)
                                                }
                                            }
                                        }
                                        DockText(
                                            "$destName · ${config.schedule ?: "Manual only"}",
                                            style = DockTypography.Footnote,
                                            maxLines = 1
                                        )
                                    }
                                    Spacer(Modifier.width(10.dp))
                                    if (isRunning) {
                                        DockCircleIconButton(
                                            icon = Icons.Rounded.StopCircle,
                                            contentDescription = "Stop backup",
                                            tint = DockColors.Red,
                                            size = 38.dp,
                                            onClick = { scope.launch { store.stop(config, appModel) } }
                                        )
                                    } else {
                                        DockCircleIconButton(
                                            icon = Icons.Rounded.PlayCircle,
                                            contentDescription = "Run backup",
                                            tint = DockColors.Blue,
                                            size = 38.dp,
                                            enabled = store.runningConfigId == null,
                                            onClick = { configToConfirm = config }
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

    configToConfirm?.let { cfg ->
        DockConfirmDialog(
            title = "Run backup now?",
            message = if (cfg.stopBeforeBackup) {
                "${cfg.targetName} will be stopped while the backup runs."
            } else {
                "Dockhand backs up ${cfg.targetName} to its configured destination."
            },
            confirmTitle = "Run backup",
            onConfirm = {
                configToConfirm = null
                scope.launch { store.run(cfg, appModel) }
            },
            onDismiss = { configToConfirm = null }
        )
    }
}

@Composable
private fun BackupDestinationsScreen(
    appModel: AppModel,
    store: BackupsStore,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    Column(modifier = Modifier.fillMaxSize().background(DockColors.Background)) {
        DockDetailTopBar(title = "Destinations", onBack = onBack)
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            store.error?.let { DockStatusBanner(it, DockColors.Red, DockColors.RedTintBg, Icons.Rounded.Warning) }
            store.actionMessage?.let { DockStatusBanner(it, DockColors.Green, DockColors.GreenTintBg, Icons.Rounded.CheckCircle) }
            DockGroupedSection(footer = "Destinations are created and edited in the Dockhand web UI.") {
                store.destinations.forEachIndexed { idx, dest ->
                    if (idx > 0) DockHairlineDivider(startIndent = 16.dp)
                    val isTesting = store.testingDestinationId == dest.id
                    val healthy = when (dest.lastTestStatus?.lowercase()) {
                        "success" -> true
                        null, "" -> null
                        else -> false
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            DockText(dest.name, style = DockTypography.Headline)
                            SelectionContainer {
                                DockText(dest.repository, style = DockTypography.MonoSmall, maxLines = 2)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                DockText(
                                    text = when (healthy) {
                                        true -> "Reachable"
                                        false -> "Unreachable"
                                        null -> "Not tested"
                                    },
                                    style = DockTypography.Caption.copy(fontWeight = FontWeight.SemiBold),
                                    color = when (healthy) {
                                        true -> DockColors.Green
                                        false -> DockColors.Red
                                        null -> DockColors.TextSecondary
                                    }
                                )
                                dest.lastTestAt?.let {
                                    DockText(it.formatIsoTimestamp(), style = DockTypography.Caption)
                                }
                            }
                            if (healthy == false && !dest.lastTestError.isNullOrBlank()) {
                                DockText(dest.lastTestError, style = DockTypography.Caption, color = DockColors.Red, maxLines = 3)
                            }
                        }
                        Spacer(Modifier.width(10.dp))
                        DockPillButton(
                            text = "Test",
                            isLoading = isTesting,
                            enabled = store.testingDestinationId == null,
                            onClick = { scope.launch { store.testDestination(dest, appModel) } },
                            modifier = Modifier.height(36.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BackupConfigDetailScreen(
    appModel: AppModel,
    store: BackupsStore,
    configId: Int,
    onBack: () -> Unit
) {
    val config = store.configs.firstOrNull { it.id == configId }
    var executions by remember { mutableStateOf<List<BackupExecutionSnapshot>>(emptyList()) }
    var snapshots by remember { mutableStateOf<List<BackupSnapshotSummary>>(emptyList()) }
    var loadingExec by remember { mutableStateOf(true) }
    var loadingSnap by remember { mutableStateOf(true) }
    var execError by remember { mutableStateOf<String?>(null) }
    var snapError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(configId, appModel.connectionScopeId) {
        val baseUrl = appModel.normalizedBaseUrl ?: return@LaunchedEffect
        val envId = appModel.selectedEnvironment?.id ?: return@LaunchedEffect
        val svc = appModel.service(baseUrl)
        coroutineScope {
            val eJob = async {
                try {
                    executions = svc.fetchBackupExecutions(configId, envId)
                } catch (e: Throwable) {
                    execError = e.dockhandUserFacingMessage
                } finally {
                    loadingExec = false
                }
            }
            val sJob = async {
                try {
                    snapshots = svc.fetchBackupSnapshots(configId)
                } catch (e: Throwable) {
                    snapError = e.dockhandUserFacingMessage
                } finally {
                    loadingSnap = false
                }
            }
            eJob.await()
            sJob.await()
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(DockColors.Background)) {
        DockDetailTopBar(title = config?.targetName ?: "Backup", onBack = onBack)
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            config?.let { cfg ->
                DockCard {
                    DockText("Configuration", style = DockTypography.Headline)
                    Spacer(Modifier.height(10.dp))
                    LabeledValueRow("Type", if (cfg.type == "stack") "Stack" else "Container")
                    DockHairlineDivider(Modifier.padding(vertical = 8.dp))
                    LabeledValueRow("Destination", store.destination(cfg.destinationId)?.name ?: "Unknown")
                    DockHairlineDivider(Modifier.padding(vertical = 8.dp))
                    LabeledValueRow("Schedule", cfg.schedule ?: "Manual only")
                    DockHairlineDivider(Modifier.padding(vertical = 8.dp))
                    LabeledValueRow("Status", if (cfg.enabled) "Active" else "Paused")
                    DockHairlineDivider(Modifier.padding(vertical = 8.dp))
                    LabeledValueRow("Stops during backup", if (cfg.stopBeforeBackup) "Yes" else "No")
                    DockHairlineDivider(Modifier.padding(vertical = 8.dp))
                    LabeledValueRow("Volumes", if (cfg.allVolumes) "All volumes" else cfg.selectedVolumes.joinToString(", "))
                    DockHairlineDivider(Modifier.padding(vertical = 8.dp))
                    val retText = if (cfg.retention.isEmpty()) "Keep all snapshots" else cfg.retention.joinToString(" · ") { "${it.key}: ${it.value}" }
                    LabeledValueRow("Retention", retText)
                }
            }

            DockGroupedSection(title = "Recent runs") {
                when {
                    execError != null -> DockText(execError!!, color = DockColors.Red, modifier = Modifier.padding(16.dp))
                    loadingExec -> Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) { DockSpinner() }
                    executions.isEmpty() -> DockText("No runs yet", color = DockColors.TextSecondary, modifier = Modifier.padding(16.dp))
                    else -> executions.forEachIndexed { idx, ex ->
                        if (idx > 0) DockHairlineDivider(startIndent = 16.dp)
                        val st = BackupRunState.fromRaw(ex.status)
                        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(Modifier.fillMaxWidth()) {
                                DockText(st.title, style = DockTypography.Subheadline.copy(fontWeight = FontWeight.SemiBold), color = backupStateColor(st))
                                Spacer(Modifier.width(8.dp))
                                ex.startedAt?.let { DockText(it.formatIsoTimestamp(), style = DockTypography.Footnote) }
                                Spacer(Modifier.weight(1f))
                                DockText(if (ex.triggeredBy == "manual") "Manual" else "Scheduled", style = DockTypography.Caption)
                            }
                            if (!ex.errorMessage.isNullOrBlank()) {
                                DockText(ex.errorMessage, style = DockTypography.Caption, color = DockColors.Red, maxLines = 3)
                            }
                            val meta = listOfNotNull(
                                ex.durationMilliseconds?.let { "${it / 1000}s" },
                                ex.dataAdded?.let { "${it.formatBytes()} added" },
                                ex.snapshotShortId
                            ).joinToString(" · ")
                            if (meta.isNotEmpty()) DockText(meta, style = DockTypography.MonoSmall)
                        }
                    }
                }
            }

            DockGroupedSection(title = "Snapshots", footer = "Restores are done from the Dockhand web UI.") {
                when {
                    snapError != null -> DockText(snapError!!, color = DockColors.Red, modifier = Modifier.padding(16.dp))
                    loadingSnap -> Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) { DockSpinner() }
                    snapshots.isEmpty() -> DockText("No snapshots", color = DockColors.TextSecondary, modifier = Modifier.padding(16.dp))
                    else -> snapshots.forEachIndexed { idx, snap ->
                        if (idx > 0) DockHairlineDivider(startIndent = 16.dp)
                        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            DockText(snap.shortId, style = DockTypography.Mono, modifier = Modifier.weight(1f))
                            snap.time?.let { DockText(it.formatIsoTimestamp(), style = DockTypography.Footnote) }
                        }
                    }
                }
            }
        }
    }
}

private fun backupStateColor(state: BackupRunState): Color = when (state) {
    BackupRunState.SUCCESS -> DockColors.Green
    BackupRunState.WARNING, BackupRunState.SKIPPED -> DockColors.Orange
    BackupRunState.FAILED -> DockColors.Red
    BackupRunState.NEVER -> DockColors.TextSecondary
}
