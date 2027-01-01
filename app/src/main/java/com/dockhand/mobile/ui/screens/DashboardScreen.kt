package com.dockhand.mobile.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dockhand.mobile.data.models.*
import com.dockhand.mobile.state.AppModel
import com.dockhand.mobile.state.BackupsStore
import com.dockhand.mobile.state.DashboardStore
import com.dockhand.mobile.ui.components.*
import com.dockhand.mobile.ui.theme.DockColors
import com.dockhand.mobile.ui.theme.DockTypography
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun DashboardScreen(
    appModel: AppModel,
    store: DashboardStore,
    backupsStore: BackupsStore,
    onOpenSettings: () -> Unit,
    onOpenContainers: (ContainerListFilter) -> Unit,
    onOpenStacks: () -> Unit,
    onOpenImages: () -> Unit,
    onOpenUpdates: () -> Unit,
    onOpenVolumes: () -> Unit,
    onOpenNetworks: () -> Unit,
    onOpenEvents: () -> Unit,
    onOpenBackups: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val loadKey = "${appModel.connectionLoadId}:${appModel.environments.size}:${appModel.dashboardRefreshRevision}"

    LaunchedEffect(loadKey) {
        store.restoreCachedSnapshot(appModel)
        store.load(appModel, showLoading = store.snapshot == null)
        while (true) {
            delay(15_000L)
            store.load(appModel, showLoading = false)
        }
    }

    LaunchedEffect(loadKey) {
        backupsStore.load(appModel)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DockColors.Background)
    ) {
        DockLargeTopHeader(
            title = "Dockhand",
            actions = {
                if (appModel.selectedProfile != null) {
                    DockCircleIconButton(
                        icon = Icons.Rounded.Refresh,
                        contentDescription = "Refresh",
                        onClick = {
                            scope.launch {
                                appModel.recoverConnectionIfNeeded()
                                store.load(appModel, showLoading = false)
                                backupsStore.load(appModel)
                            }
                        }
                    )
                }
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
            EnvironmentHeaderBar(appModel = appModel)

            val env = appModel.selectedEnvironment
            if (env != null) {
                store.error?.let { err ->
                    DockStatusBanner(
                        text = err,
                        tint = DockColors.Red,
                        backgroundColor = DockColors.RedTintBg,
                        icon = Icons.Rounded.Warning
                    )
                }

                val snap = store.snapshot
                if (snap != null) {
                    DashboardEnvironmentCard(
                        environment = env,
                        snapshot = snap,
                        host = store.host,
                        store = store,
                        backupsStore = backupsStore,
                        onOpenContainers = onOpenContainers,
                        onOpenStacks = onOpenStacks,
                        onOpenImages = onOpenImages,
                        onOpenUpdates = onOpenUpdates,
                        onOpenVolumes = onOpenVolumes,
                        onOpenNetworks = onOpenNetworks,
                        onOpenEvents = onOpenEvents,
                        onOpenBackups = onOpenBackups
                    )
                } else if (store.isLoading) {
                    DockCard {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            DockSpinner(size = 20.dp)
                            DockText("Loading environment stats", color = DockColors.TextSecondary)
                        }
                    }
                } else {
                    DockCard {
                        DockText(env.name, style = DockTypography.Title2)
                        Spacer(Modifier.height(4.dp))
                        DockText(env.hostSummary, color = DockColors.TextSecondary)
                        Spacer(Modifier.height(14.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            SummaryMetric("Protocol", env.protocol.uppercase(), Modifier.weight(1f))
                            SummaryMetric("Port", env.port.toString(), Modifier.weight(1f))
                            SummaryMetric("Type", env.connectionType.connectionTypeLabel, Modifier.weight(1f))
                        }
                    }
                }
            } else {
                DashboardEmptyState(
                    noServer = appModel.serverProfiles.isEmpty(),
                    onOpenSettings = onOpenSettings
                )
            }
        }
    }
}

@Composable
private fun DashboardEnvironmentCard(
    environment: DockhandEnvironment,
    snapshot: DashboardEnvironmentSnapshot,
    host: DashboardHostSnapshot?,
    store: DashboardStore,
    backupsStore: BackupsStore,
    onOpenContainers: (ContainerListFilter) -> Unit,
    onOpenStacks: () -> Unit,
    onOpenImages: () -> Unit,
    onOpenUpdates: () -> Unit,
    onOpenVolumes: () -> Unit,
    onOpenNetworks: () -> Unit,
    onOpenEvents: () -> Unit,
    onOpenBackups: () -> Unit
) {
    DockCard(
        cornerRadius = 12.dp,
        backgroundColor = DockColors.CardSurface,
        borderColor = DockColors.Hairline,
        contentPadding = PaddingValues(14.dp)
    ) {
        // Hero Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            val iconShape = RoundedCornerShape(10.dp)
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(iconShape)
                    .background(DockColors.BlueTintBg)
                    .border(1.dp, DockColors.Blue.copy(alpha = 0.28f), iconShape),
                contentAlignment = Alignment.Center
            ) {
                DockIcon(Icons.Rounded.Public, tint = DockColors.Blue, size = 24.dp)
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DockText(environment.name, style = DockTypography.Title2, maxLines = 1)
                    DockIcon(
                        imageVector = if (snapshot.online) Icons.Rounded.Wifi else Icons.Rounded.WifiOff,
                        tint = if (snapshot.online) DockColors.Green else DockColors.TextSecondary,
                        size = 16.dp
                    )
                }
                DockText(
                    text = environment.hostSummary,
                    style = DockTypography.MonoSmall,
                    color = DockColors.TextSecondary,
                    maxLines = 2
                )
                store.lastUpdatedMs?.let { ts ->
                    val timeText = ts.formatTimeClock()
                    val label = if (store.isShowingCachedSnapshot) {
                        "Cached snapshot · $timeText"
                    } else {
                        "Live refresh 15s · $timeText"
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (store.isRefreshingCachedSnapshot) {
                            DockSpinner(size = 11.dp)
                        }
                        DockText(label, style = DockTypography.Caption)
                    }
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        // 2x2 Metadata Chips
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            MetadataChip(
                title = "Connection",
                value = environment.connectionType.connectionTypeLabel,
                icon = Icons.Rounded.Link,
                modifier = Modifier.weight(1f)
            )
            MetadataChip(
                title = "Docker",
                value = host?.docker?.serverVersion ?: "Unknown",
                icon = Icons.Rounded.Inventory2,
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            MetadataChip(
                title = "CPU",
                value = (host?.host?.cpus ?: 0).coresText(),
                icon = Icons.Rounded.Memory,
                modifier = Modifier.weight(1f)
            )
            MetadataChip(
                title = "Memory",
                value = (host?.host?.memory ?: snapshot.metrics.memoryTotal).formatBytes(),
                icon = Icons.Rounded.DeveloperBoard,
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(Modifier.height(12.dp))

        // Health Banner
        val healthy = snapshot.containers.unhealthy == 0
        val healthColor = if (healthy) DockColors.Green else DockColors.Orange
        val healthBg = if (healthy) DockColors.GreenTintBg else DockColors.OrangeTintBg
        val healthText = if (healthy) {
            "All containers healthy"
        } else {
            "${snapshot.containers.unhealthy} unhealthy containers"
        }
        val healthShape = RoundedCornerShape(9.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(healthShape)
                .background(healthBg)
                .border(1.dp, healthColor.copy(alpha = 0.25f), healthShape)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            DockIcon(
                imageVector = if (healthy) Icons.Rounded.CheckCircle else Icons.Rounded.Warning,
                tint = healthColor,
                size = 18.dp
            )
            DockText(
                text = healthText,
                style = DockTypography.Subheadline.copy(fontWeight = FontWeight.SemiBold),
                color = healthColor
            )
        }

        Spacer(Modifier.height(16.dp))

        // Resources Section
        DockText("RESOURCES", style = DockTypography.Caption2, color = DockColors.TextSecondary)
        Spacer(Modifier.height(10.dp))
        ResourceUsageRow(
            title = "CPU",
            icon = Icons.Rounded.Memory,
            value = snapshot.metrics.cpuPercent.formatPercent(),
            detail = null,
            progress = (snapshot.metrics.cpuPercent / 100.0).toFloat()
        )
        Spacer(Modifier.height(12.dp))
        ResourceUsageRow(
            title = "Memory",
            icon = Icons.Rounded.DeveloperBoard,
            value = snapshot.metrics.memoryPercent.formatPercent(),
            detail = "${snapshot.metrics.memoryUsed.formatBytes()} / ${snapshot.metrics.memoryTotal.formatBytes()}",
            progress = (snapshot.metrics.memoryPercent / 100.0).toFloat()
        )

        Spacer(Modifier.height(16.dp))

        // Containers Status 3x2 Grid
        DockText("CONTAINERS", style = DockTypography.Caption2, color = DockColors.TextSecondary)
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            StatusTile(
                title = "Running",
                value = snapshot.containers.running,
                icon = Icons.Rounded.PlayArrow,
                tint = DockColors.Green,
                onClick = { onOpenContainers(ContainerListFilter.State("running")) },
                modifier = Modifier.weight(1f)
            )
            StatusTile(
                title = "Stopped",
                value = snapshot.containers.stopped,
                icon = Icons.Rounded.Stop,
                tint = DockColors.TextSecondary,
                onClick = { onOpenContainers(ContainerListFilter.Stopped) },
                modifier = Modifier.weight(1f)
            )
            StatusTile(
                title = "Paused",
                value = snapshot.containers.paused,
                icon = Icons.Rounded.Pause,
                tint = DockColors.Orange,
                onClick = { onOpenContainers(ContainerListFilter.State("paused")) },
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            StatusTile(
                title = "Restarting",
                value = snapshot.containers.restarting,
                icon = Icons.Rounded.Refresh,
                tint = DockColors.Green,
                onClick = { onOpenContainers(ContainerListFilter.State("restarting")) },
                modifier = Modifier.weight(1f)
            )
            StatusTile(
                title = "Alerts",
                value = snapshot.containers.unhealthy,
                icon = Icons.Rounded.Warning,
                tint = if (snapshot.containers.unhealthy == 0) DockColors.Green else DockColors.Orange,
                onClick = { onOpenContainers(ContainerListFilter.Unhealthy) },
                modifier = Modifier.weight(1f)
            )
            StatusTile(
                title = "Updates",
                value = snapshot.containers.pendingUpdates,
                icon = Icons.Rounded.ArrowCircleUp,
                tint = if (snapshot.containers.pendingUpdates == 0) DockColors.TextSecondary else DockColors.Blue,
                emphasized = snapshot.containers.pendingUpdates > 0,
                onClick = onOpenUpdates,
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(Modifier.height(10.dp))
        DockClickableSurface(
            onClick = { onOpenContainers(ContainerListFilter.All) },
            shape = RoundedCornerShape(9.dp),
            backgroundColor = DockColors.InnerSurface,
            borderColor = DockColors.Hairline,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 10.dp, horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                DockText("Total containers", style = DockTypography.Subheadline, color = DockColors.TextSecondary)
                Spacer(Modifier.weight(1f))
                DockText(snapshot.containers.total.toString(), style = DockTypography.Headline)
                Spacer(Modifier.width(6.dp))
                DockChevron()
            }
        }

        Spacer(Modifier.height(16.dp))

        // Inventory 2-column Grid
        DockText("INVENTORY", style = DockTypography.Caption2, color = DockColors.TextSecondary)
        Spacer(Modifier.height(10.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            InventoryTile(
                title = "Images",
                value = snapshot.images.total.toString(),
                detail = snapshot.images.totalSize.formatBytes(),
                icon = Icons.Rounded.Collections,
                onClick = onOpenImages,
                modifier = Modifier.weight(1f)
            )
            InventoryTile(
                title = "Stacks",
                value = snapshot.stacks.total.toString(),
                detail = "${snapshot.stacks.running} running · ${snapshot.stacks.stopped} stopped",
                icon = Icons.Rounded.Layers,
                onClick = onOpenStacks,
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            InventoryTile(
                title = "Volumes",
                value = snapshot.volumes.total.toString(),
                detail = if (snapshot.volumes.totalSize > 0) snapshot.volumes.totalSize.formatBytes() else "No size data",
                icon = Icons.Rounded.Storage,
                onClick = onOpenVolumes,
                modifier = Modifier.weight(1f)
            )
            InventoryTile(
                title = "Networks",
                value = snapshot.networks.total.toString(),
                detail = host?.host?.storageDriver ?: "Ready",
                icon = Icons.Rounded.Hub,
                onClick = onOpenNetworks,
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            InventoryTile(
                title = "Events",
                value = snapshot.events.today.toString(),
                detail = "${snapshot.events.total} total",
                icon = Icons.Rounded.Timeline,
                onClick = onOpenEvents,
                modifier = Modifier.weight(1f)
            )
            if (backupsStore.isAvailable == true) {
                InventoryTile(
                    title = "Backups",
                    value = backupsStore.configs.size.toString(),
                    detail = if (backupsStore.failedCount > 0) "${backupsStore.failedCount} failed" else "No failures",
                    icon = Icons.Rounded.History,
                    onClick = onOpenBackups,
                    modifier = Modifier.weight(1f)
                )
            } else {
                InventoryTile(
                    title = "Build cache",
                    value = snapshot.buildCacheSize.formatBytes(),
                    detail = "Containers ${snapshot.containersSize.formatBytes()}",
                    icon = Icons.Rounded.Inventory2,
                    onClick = null,
                    modifier = Modifier.weight(1f)
                )
            }
        }
        if (backupsStore.isAvailable == true) {
            Spacer(Modifier.height(8.dp))
            InventoryTile(
                title = "Build cache",
                value = snapshot.buildCacheSize.formatBytes(),
                detail = "Containers ${snapshot.containersSize.formatBytes()}",
                icon = Icons.Rounded.Inventory2,
                onClick = null,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun MetadataChip(
    title: String,
    value: String,
    icon: ImageVector,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(9.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .background(DockColors.InnerSurface)
            .border(1.dp, DockColors.Hairline, shape)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            DockIcon(icon, tint = DockColors.TextSecondary, size = 13.dp)
            DockText(title, style = DockTypography.Caption, color = DockColors.TextSecondary, maxLines = 1)
        }
        DockText(value, style = DockTypography.Subheadline.copy(fontWeight = FontWeight.SemiBold), maxLines = 2)
    }
}

@Composable
private fun ResourceUsageRow(
    title: String,
    icon: ImageVector,
    value: String,
    detail: String?,
    progress: Float
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                DockIcon(icon, tint = DockColors.TextSecondary, size = 16.dp)
                DockText(title, style = DockTypography.Subheadline, color = DockColors.TextSecondary)
            }
            Spacer(Modifier.weight(1f))
            Column(horizontalAlignment = Alignment.End) {
                DockText(value, style = DockTypography.Headline)
                if (detail != null) {
                    DockText(detail, style = DockTypography.Caption, color = DockColors.TextSecondary)
                }
            }
        }
        DockProgressBar(progress = progress, tint = DockColors.Green)
    }
}

@Composable
private fun StatusTile(
    title: String,
    value: Int,
    icon: ImageVector,
    tint: Color,
    emphasized: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    DockClickableSurface(
        onClick = onClick,
        shape = RoundedCornerShape(9.dp),
        backgroundColor = if (emphasized) tint.copy(alpha = 0.18f) else DockColors.InnerSurface,
        borderColor = if (emphasized) tint.copy(alpha = 0.35f) else DockColors.Hairline,
        modifier = modifier.heightIn(min = 78.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            DockIcon(icon, tint = tint, size = 16.dp)
            DockText(value.toString(), style = DockTypography.Title3)
            DockText(title, style = DockTypography.Caption, color = DockColors.TextSecondary, maxLines = 1)
        }
    }
}

@Composable
private fun InventoryTile(
    title: String,
    value: String,
    detail: String,
    icon: ImageVector,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(9.dp)
    val content: @Composable () -> Unit = {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                DockIcon(icon, tint = DockColors.TextSecondary, size = 15.dp)
                DockText(title, style = DockTypography.Caption.copy(fontWeight = FontWeight.Medium), color = DockColors.TextSecondary, maxLines = 1)
            }
            DockText(value, style = DockTypography.Title3, maxLines = 1)
            DockText(detail, style = DockTypography.Caption, color = DockColors.TextSecondary, maxLines = 2)
        }
    }
    if (onClick != null) {
        DockClickableSurface(
            onClick = onClick,
            shape = shape,
            backgroundColor = DockColors.InnerSurface,
            borderColor = DockColors.Hairline,
            modifier = modifier.heightIn(min = 84.dp)
        ) { content() }
    } else {
        Box(
            modifier = modifier
                .heightIn(min = 84.dp)
                .clip(shape)
                .background(DockColors.InnerSurface)
                .border(1.dp, DockColors.Hairline, shape)
        ) { content() }
    }
}

@Composable
private fun SummaryMetric(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        DockText(label.uppercase(), style = DockTypography.Caption2, color = DockColors.TextSecondary)
        DockText(value, style = DockTypography.Headline)
    }
}

@Composable
private fun DashboardEmptyState(noServer: Boolean, onOpenSettings: () -> Unit) {
    DockCard(contentPadding = PaddingValues(28.dp)) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            DockIcon(
                imageVector = if (noServer) Icons.Rounded.Dns else Icons.Rounded.Public,
                tint = DockColors.TextSecondary,
                size = 42.dp
            )
            DockText(
                text = if (noServer) "No server configured" else "No environment selected",
                style = DockTypography.Title3
            )
            DockText(
                text = if (noServer) {
                    "Add a Dockhand server to start switching environments."
                } else {
                    "Configure Dockhand in Settings or refresh the environment list."
                },
                style = DockTypography.Subheadline,
                color = DockColors.TextSecondary
            )
            if (noServer) {
                Spacer(Modifier.height(4.dp))
                DockPillButton(
                    text = "Settings",
                    icon = Icons.Rounded.Settings,
                    onClick = onOpenSettings,
                    backgroundColor = DockColors.Blue,
                    contentColor = Color.White,
                    borderColor = Color.Transparent,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}
