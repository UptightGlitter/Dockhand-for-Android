package com.dockhand.mobile.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Notes
import androidx.compose.material.icons.rounded.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dockhand.mobile.data.models.*
import com.dockhand.mobile.state.AppModel
import com.dockhand.mobile.state.ContainersStore
import com.dockhand.mobile.ui.components.*
import com.dockhand.mobile.ui.theme.DockColors
import com.dockhand.mobile.ui.theme.DockTypography
import kotlinx.coroutines.launch

private enum class ContainerListSort(val title: String) {
    NAME("Name"),
    STATE("State")
}

@Composable
fun ContainersScreen(
    appModel: AppModel,
    store: ContainersStore,
    requestedFilter: ContainerListFilter,
    filterRevision: Int,
    onSelectContainer: (DockhandContainer) -> Unit
) {
    val scope = rememberCoroutineScope()
    var sort by remember { mutableStateOf(ContainerListSort.NAME) }
    var stateFilter by remember { mutableStateOf<ContainerListFilter>(ContainerListFilter.All) }
    var searchText by remember { mutableStateOf("") }
    var showFilterMenu by remember { mutableStateOf(false) }
    var updatesDrawerExpanded by remember { mutableStateOf(false) }
    var updatesToConfirm by remember { mutableStateOf<List<PendingContainerUpdate>>(emptyList()) }

    LaunchedEffect(filterRevision) {
        stateFilter = requestedFilter
    }

    LaunchedEffect("${appModel.connectionLoadId}:${appModel.dashboardRefreshRevision}") {
        store.load(appModel)
    }

    val pendingList = store.sortedPendingUpdates

    LaunchedEffect(store.isUpdatingBatch, pendingList.isEmpty()) {
        if (store.isUpdatingBatch) {
            updatesDrawerExpanded = true
        } else if (pendingList.isEmpty()) {
            updatesDrawerExpanded = false
        }
    }

    val availableStates = remember(store.containers) {
        store.containers.map {
            val s = it.state.normalizedDockhandState
            if (s == "exited" || s == "stopped") "stopped" else s
        }.distinct().sortedWith(compareBy<String> { it.dockhandStateRank }.thenBy { it })
    }

    val filteredContainers = remember(store.containers, stateFilter, searchText, sort) {
        val list = store.containers.filter {
            stateFilter.matches(it) && searchText.isSearchMatch(listOf(it.name, it.image))
        }
        when (sort) {
            ContainerListSort.NAME -> list.sortedBy { it.name.lowercase() }
            ContainerListSort.STATE -> list.sortedWith(
                compareBy<DockhandContainer> { it.state.dockhandStateRank }.thenBy { it.name.lowercase() }
            )
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DockColors.Background)
    ) {
        DockLargeTopHeader(
            title = "Containers",
            actions = {
                DockCircleIconButton(
                    icon = Icons.Rounded.Refresh,
                    contentDescription = "Refresh",
                    onClick = {
                        scope.launch {
                            appModel.recoverConnectionIfNeeded()
                            store.load(appModel)
                        }
                    }
                )
                Spacer(Modifier.width(6.dp))
                DockCircleIconButton(
                    icon = Icons.Rounded.FilterList,
                    contentDescription = "Filter and sort",
                    tint = if (stateFilter != ContainerListFilter.All) DockColors.Blue else DockColors.TextPrimary,
                    onClick = { showFilterMenu = true }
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

            DockSearchBar(
                query = searchText,
                onQueryChange = { searchText = it },
                placeholder = "Search containers"
            )

            store.error?.let {
                DockStatusBanner(it, DockColors.Red, DockColors.RedTintBg, Icons.Rounded.Warning)
            }

            store.updateStatusBanner?.let { msg ->
                if (!store.isCheckingUpdates && !store.isUpdatingBatch) {
                    DockStatusBanner(
                        text = msg,
                        tint = if (pendingList.isNotEmpty()) DockColors.Blue else DockColors.Green,
                        backgroundColor = if (pendingList.isNotEmpty()) DockColors.BlueTintBg else DockColors.GreenTintBg,
                        icon = if (pendingList.isNotEmpty()) Icons.Rounded.ArrowCircleUp else Icons.Rounded.CheckCircle
                    )
                }
            }

            if (stateFilter != ContainerListFilter.All) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DockClickableSurface(
                        onClick = { stateFilter = ContainerListFilter.All },
                        shape = RoundedCornerShape(7.dp),
                        backgroundColor = DockColors.BlueTintBg,
                        borderColor = DockColors.Blue.copy(alpha = 0.35f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            DockText(stateFilter.title, style = DockTypography.Caption, color = DockColors.Blue)
                            DockIcon(Icons.Rounded.Close, tint = DockColors.Blue, size = 14.dp)
                        }
                    }
                }
            }

            DockGroupedSection(title = "Containers") {
                when {
                    appModel.isLoadingEnvironments && appModel.selectedEnvironment == nilOrNull() -> {
                        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            DockSpinner(size = 18.dp)
                            DockText("Loading environments…", color = DockColors.TextSecondary)
                        }
                    }
                    store.isLoading && store.containers.isEmpty() -> {
                        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            DockSpinner(size = 18.dp)
                            DockText("Loading…", color = DockColors.TextSecondary)
                        }
                    }
                    filteredContainers.isEmpty() -> {
                        val emptyMsg = when {
                            searchText.trim().isNotEmpty() -> "No results for “${searchText.trim()}”"
                            stateFilter == ContainerListFilter.All -> "No containers"
                            else -> "No containers in ${stateFilter.title}"
                        }
                        DockText(emptyMsg, color = DockColors.TextSecondary, modifier = Modifier.padding(16.dp))
                    }
                    else -> {
                        filteredContainers.forEachIndexed { idx, container ->
                            if (idx > 0) DockHairlineDivider(startIndent = 52.dp)
                            ContainerRow(
                                container = container,
                                hasUpdate = store.pendingUpdate(container) != null,
                                appModel = appModel,
                                onClick = { onSelectContainer(container) }
                            )
                        }
                    }
                }
            }
        }

        if (appModel.selectedEnvironment != null) {
            ContainerUpdatesDockPanel(
                appModel = appModel,
                store = store,
                pendingUpdates = pendingList,
                totalContainers = store.containers.size,
                expanded = updatesDrawerExpanded,
                onToggleExpanded = { updatesDrawerExpanded = !updatesDrawerExpanded },
                onCheckUpdates = { scope.launch { store.checkForUpdates(appModel) } },
                onRequestUpdate = { batch -> updatesToConfirm = batch },
                onOpenContainer = { update ->
                    store.container(update.containerId, update.containerName)?.let(onSelectContainer)
                }
            )
        }
    }

    if (updatesToConfirm.isNotEmpty()) {
        val count = updatesToConfirm.size
        DockConfirmDialog(
            title = if (count == 1) "Update ${updatesToConfirm.first().containerName}?" else "Update $count containers?",
            message = "Dockhand pulls the newer images and recreates the selected container${if (count == 1) "" else "s"} while preserving their configuration.",
            confirmTitle = if (count == 1) "Update" else "Update $count",
            onConfirm = {
                val batch = updatesToConfirm
                updatesToConfirm = emptyList()
                scope.launch { store.updatePendingContainers(batch, appModel) }
            },
            onDismiss = { updatesToConfirm = emptyList() }
        )
    }

    if (showFilterMenu) {
        DockActionMenuSheet(
            title = "Sort & Filter",
            onDismiss = { showFilterMenu = false }
        ) {
            DockText(
                "SORT",
                style = DockTypography.Caption2,
                color = DockColors.TextSecondary,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp)
            )
            ContainerListSort.entries.forEach { option ->
                DockMenuItem(
                    title = option.title,
                    selected = sort == option,
                    onClick = {
                        sort = option
                        showFilterMenu = false
                    }
                )
            }
            DockHairlineDivider()
            DockText(
                "FILTER",
                style = DockTypography.Caption2,
                color = DockColors.TextSecondary,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp)
            )
            DockMenuItem(
                title = "All states",
                selected = stateFilter == ContainerListFilter.All,
                onClick = {
                    stateFilter = ContainerListFilter.All
                    showFilterMenu = false
                }
            )
            availableStates.forEach { st ->
                val filter = if (st == "stopped") ContainerListFilter.Stopped else ContainerListFilter.State(st)
                DockMenuItem(
                    title = filter.title,
                    selected = stateFilter == filter,
                    onClick = {
                        stateFilter = filter
                        showFilterMenu = false
                    }
                )
            }
            DockMenuItem(
                title = "Unhealthy",
                selected = stateFilter == ContainerListFilter.Unhealthy,
                onClick = {
                    stateFilter = ContainerListFilter.Unhealthy
                    showFilterMenu = false
                }
            )
        }
    }
}

@Composable
private fun ContainerUpdatesDockPanel(
    appModel: AppModel,
    store: ContainersStore,
    pendingUpdates: List<PendingContainerUpdate>,
    totalContainers: Int,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    onCheckUpdates: () -> Unit,
    onRequestUpdate: (List<PendingContainerUpdate>) -> Unit,
    onOpenContainer: (PendingContainerUpdate) -> Unit
) {
    val hasUpdates = pendingUpdates.isNotEmpty()
    val showHeaderStrip = hasUpdates || store.isCheckingUpdates || store.isUpdatingBatch || store.lastCheckFoundNoUpdates
    val panelShape = RoundedCornerShape(14.dp)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(DockColors.Background)
    ) {
        DockHairlineDivider()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .clip(panelShape)
                .background(DockColors.CardSurfaceElevated)
                .border(1.dp, DockColors.HairlineStrong, panelShape)
        ) {
            // Collapsible header bar (modeled after compact expandable step drawer)
            if (showHeaderStrip) {
                val headerContent: @Composable () -> Unit = {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        when {
                            store.isCheckingUpdates || store.isUpdatingBatch -> {
                                DockSpinner(size = 15.dp, color = DockColors.Blue)
                            }
                            hasUpdates -> {
                                DockIcon(Icons.Rounded.ArrowCircleUp, tint = DockColors.Blue, size = 16.dp)
                            }
                            else -> {
                                DockIcon(Icons.Rounded.CheckCircleOutline, tint = DockColors.Green, size = 16.dp)
                            }
                        }

                        val headerLabel = when {
                            store.isCheckingUpdates -> "Checking for updates…"
                            store.isUpdatingBatch -> store.batchUpdateMessage.ifBlank { "Updating containers…" }
                            hasUpdates -> "${pendingUpdates.size} update${if (pendingUpdates.size == 1) "" else "s"} available"
                            else -> "All containers up to date"
                        }

                        DockText(
                            text = headerLabel,
                            style = DockTypography.Subheadline.copy(fontWeight = FontWeight.Medium),
                            color = DockColors.TextPrimary,
                            maxLines = 1,
                            modifier = Modifier.weight(1f)
                        )

                        val countLabel = when {
                            store.isCheckingUpdates && store.checkedContainersCount != null && store.checkedContainersTotal != null -> {
                                "${store.checkedContainersCount}/${store.checkedContainersTotal}"
                            }
                            store.isUpdatingBatch && store.updatingContainerIds.isNotEmpty() -> {
                                "${store.completedUpdateIds.size}/${store.updatingContainerIds.size}"
                            }
                            hasUpdates && totalContainers > 0 -> {
                                "${pendingUpdates.size}/$totalContainers"
                            }
                            hasUpdates -> pendingUpdates.size.toString()
                            else -> null
                        }

                        if (countLabel != null) {
                            DockText(
                                text = countLabel,
                                style = DockTypography.MonoSmall,
                                color = DockColors.TextSecondary
                            )
                        }

                        if (hasUpdates) {
                            DockIcon(
                                imageVector = if (expanded) Icons.Rounded.KeyboardArrowDown else Icons.Rounded.KeyboardArrowUp,
                                tint = DockColors.TextSecondary,
                                size = 19.dp
                            )
                        }
                    }
                }
                if (hasUpdates) {
                    DockClickableSurface(
                        onClick = onToggleExpanded,
                        shape = RoundedCornerShape(0.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) { headerContent() }
                } else {
                    headerContent()
                }

                // Live progress strip during update checks or batch updates
                if (store.isCheckingUpdates || store.isUpdatingBatch) {
                    val progress = when {
                        store.isCheckingUpdates -> store.updateCheckProgress ?: 0.15f
                        store.updatingContainerIds.isNotEmpty() -> {
                            (store.completedUpdateIds.size.toFloat() / store.updatingContainerIds.size.toFloat()).coerceAtLeast(0.08f)
                        }
                        else -> 0.15f
                    }
                    DockProgressBar(
                        progress = progress,
                        tint = DockColors.Blue,
                        height = 2.5.dp,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                // Expandable list of containers with pending updates
                AnimatedVisibility(
                    visible = expanded && hasUpdates,
                    enter = expandVertically(expandFrom = Alignment.Bottom) + fadeIn(),
                    exit = shrinkVertically(shrinkTowards = Alignment.Bottom) + fadeOut()
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        DockHairlineDivider()
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 220.dp)
                                .verticalScroll(rememberScrollState())
                                .padding(vertical = 4.dp)
                        ) {
                            pendingUpdates.forEachIndexed { idx, update ->
                                if (idx > 0) DockHairlineDivider(startIndent = 46.dp)
                                val isDone = update.containerId in store.completedUpdateIds
                                val isRunning = store.isUpdatingBatch && update.containerId in store.updatingContainerIds && !isDone
                                DockClickableSurface(
                                    onClick = { onOpenContainer(update) },
                                    shape = RoundedCornerShape(0.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        when {
                                            isDone -> {
                                                Box(
                                                    modifier = Modifier.size(24.dp),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    DockIcon(
                                                        Icons.Rounded.CheckCircleOutline,
                                                        tint = DockColors.Green,
                                                        size = 19.dp
                                                    )
                                                }
                                            }
                                            isRunning -> {
                                                Box(
                                                    modifier = Modifier.size(24.dp),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    DockSpinner(size = 16.dp, color = DockColors.Blue)
                                                }
                                            }
                                            else -> {
                                                DockContainerIcon(
                                                    image = update.currentImage,
                                                    name = update.containerName,
                                                    appModel = appModel,
                                                    size = 24.dp
                                                )
                                            }
                                        }

                                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                            DockText(
                                                text = update.containerName,
                                                style = DockTypography.Subheadline.copy(fontWeight = FontWeight.Medium),
                                                color = if (isDone) DockColors.TextSecondary else DockColors.TextPrimary,
                                                maxLines = 1
                                            )
                                            val tagDetail = update.newerTags.lastOrNull()?.let { "→ $it" } ?: update.currentImage
                                            DockText(
                                                text = tagDetail,
                                                style = DockTypography.Caption,
                                                color = DockColors.TextSecondary,
                                                maxLines = 1
                                            )
                                        }

                                        if (!isDone && !isRunning) {
                                            DockCircleIconButton(
                                                icon = Icons.Rounded.ArrowCircleUp,
                                                contentDescription = "Update ${update.containerName}",
                                                tint = DockColors.Blue,
                                                size = 30.dp,
                                                enabled = !store.isUpdateBusy,
                                                onClick = { onRequestUpdate(listOf(update)) }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                DockHairlineDivider()
            }

            // Bottom action bar: single smart button (Check for updates <-> Update N containers)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (hasUpdates) {
                    val count = pendingUpdates.size
                    DockPillButton(
                        text = if (store.isUpdatingBatch) {
                            "Updating (${store.completedUpdateIds.size}/${store.updatingContainerIds.size})…"
                        } else {
                            "Update $count container${if (count == 1) "" else "s"}"
                        },
                        icon = Icons.Rounded.ArrowCircleUp,
                        isLoading = store.isUpdatingBatch,
                        enabled = !store.isUpdateBusy,
                        onClick = { onRequestUpdate(pendingUpdates) },
                        backgroundColor = DockColors.BlueDeep,
                        contentColor = Color.White,
                        borderColor = DockColors.Blue,
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp)
                    )
                    DockCircleIconButton(
                        icon = Icons.Rounded.Refresh,
                        contentDescription = "Check for updates again",
                        tint = DockColors.TextPrimary,
                        size = 40.dp,
                        enabled = !store.isUpdateBusy,
                        onClick = onCheckUpdates
                    )
                } else {
                    DockPillButton(
                        text = if (store.isCheckingUpdates) "Checking for updates…" else "Check for updates",
                        icon = Icons.Rounded.ArrowCircleUp,
                        isLoading = store.isCheckingUpdates,
                        enabled = !store.isUpdateBusy,
                        onClick = onCheckUpdates,
                        backgroundColor = DockColors.InnerSurface,
                        contentColor = DockColors.TextPrimary,
                        borderColor = DockColors.HairlineStrong,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(40.dp)
                    )
                }
            }
        }
    }
}

private fun nilOrNull(): Any? = null

@Composable
private fun ContainerRow(
    container: DockhandContainer,
    hasUpdate: Boolean,
    appModel: AppModel,
    onClick: () -> Unit
) {
    DockClickableSurface(
        onClick = onClick,
        shape = RoundedCornerShape(0.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            DockContainerIcon(
                image = container.image,
                name = container.name,
                appModel = appModel,
                size = 30.dp
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                    DockText(
                        text = container.name,
                        style = DockTypography.Headline.copy(fontSize = 15.5.sp),
                        maxLines = 1,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        val isRunning = container.state.normalizedDockhandState == "running"
                        DockText(
                            text = container.state.dockhandStateLabel.uppercase(),
                            style = DockTypography.Caption.copy(fontWeight = FontWeight.Bold, fontSize = 11.5.sp),
                            color = if (isRunning) DockColors.Green else DockColors.TextSecondary
                        )
                        if (hasUpdate) {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(DockColors.BlueTintBg)
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                DockIcon(Icons.Rounded.ArrowCircleUp, tint = DockColors.Blue, size = 12.dp)
                                DockText(
                                    "Update",
                                    style = DockTypography.Caption2,
                                    color = DockColors.Blue
                                )
                            }
                        }
                    }
                }
                DockText(
                    text = container.image,
                    style = DockTypography.Subheadline,
                    color = DockColors.TextSecondary,
                    maxLines = 1
                )
                val subtitle = buildString {
                    append(container.primaryPortLabel)
                    if (container.networkSummary.isNotEmpty()) {
                        append("  ")
                        append(container.networkSummary)
                    }
                }
                DockText(
                    text = subtitle,
                    style = DockTypography.Footnote,
                    color = DockColors.TextSecondary,
                    maxLines = 1
                )
            }
            Spacer(Modifier.width(8.dp))
            DockChevron()
        }
    }
}

@Composable
fun ContainerDetailScreen(
    initialContainer: DockhandContainer,
    scopeSnapshot: DockhandConnectionScope,
    appModel: AppModel,
    store: ContainersStore,
    onBack: () -> Unit,
    onOpenLogs: (id: String, name: String) -> Unit,
    onOpenShell: (id: String, name: String) -> Unit
) {
    val coroutineScope = rememberCoroutineScope()
    val context = LocalContext.current
    var showUpdateConfirm by remember { mutableStateOf(false) }

    LaunchedEffect(initialContainer.id) {
        store.actionMessage = null
        store.error = null
    }

    val isCurrentScope = appModel.isCurrentScope(scopeSnapshot)
    val liveContainer = if (isCurrentScope) {
        store.container(initialContainer.id, initialContainer.name) ?: initialContainer
    } else initialContainer
    val envForPorts = appModel.environment(scopeSnapshot)
    val portAccesses = liveContainer.publishedPortAccesses(envForPorts)
    val pendingUpdate = store.pendingUpdate(liveContainer)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DockColors.Background)
    ) {
        DockDetailTopBar(title = liveContainer.name, onBack = onBack)

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Hero card
            DockCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    DockContainerIcon(
                        image = liveContainer.image,
                        name = liveContainer.name,
                        appModel = appModel,
                        size = 42.dp
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        DockText(liveContainer.name, style = DockTypography.Title2)
                        DockText(liveContainer.image, style = DockTypography.Subheadline, color = DockColors.TextSecondary)
                        DockText(liveContainer.status, style = DockTypography.Subheadline)
                    }
                }
            }

            if (!isCurrentScope) {
                DockStatusBanner(
                    "Server or environment changed. Go back and reopen this container before running actions.",
                    DockColors.Orange,
                    DockColors.OrangeTintBg,
                    Icons.Rounded.Warning
                )
            }

            store.error?.let {
                DockStatusBanner(it, DockColors.Red, DockColors.RedTintBg, Icons.Rounded.Warning)
            } ?: store.actionMessage?.let {
                DockStatusBanner(it, DockColors.Green, DockColors.GreenTintBg, Icons.Rounded.CheckCircle)
            }

            if (pendingUpdate != null) {
                DockCard(
                    backgroundColor = DockColors.BlueTintBg,
                    borderColor = DockColors.Blue.copy(alpha = 0.30f)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DockIcon(Icons.Rounded.ArrowCircleUp, tint = DockColors.Blue, size = 20.dp)
                        DockText("Update available", style = DockTypography.Headline, color = DockColors.Blue)
                    }
                    pendingUpdate.newerTags.lastOrNull()?.let { newest ->
                        Spacer(Modifier.height(6.dp))
                        DockText("Newer image: $newest", style = DockTypography.Footnote)
                    }
                    Spacer(Modifier.height(12.dp))
                    DockPillButton(
                        text = "Update container",
                        icon = Icons.Rounded.ArrowCircleUp,
                        isLoading = store.updatingContainerId == liveContainer.id,
                        enabled = isCurrentScope && store.updatingContainerId == null && store.activeActionId == null,
                        onClick = { showUpdateConfirm = true },
                        backgroundColor = DockColors.Blue,
                        contentColor = Color.White,
                        borderColor = Color.Transparent,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            // Actions Card (3 + 2 grid)
            DockCard {
                DockText("ACTIONS", style = DockTypography.Caption2, color = DockColors.TextSecondary)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    ContainerActionTile(ContainerAction.START, "Start", Icons.Rounded.PlayArrow, liveContainer, isCurrentScope, store, appModel, Modifier.weight(1f))
                    ContainerActionTile(ContainerAction.STOP, "Stop", Icons.Rounded.Stop, liveContainer, isCurrentScope, store, appModel, Modifier.weight(1f))
                    ContainerActionTile(ContainerAction.RESTART, "Restart", Icons.Rounded.Refresh, liveContainer, isCurrentScope, store, appModel, Modifier.weight(1f))
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    ContainerActionTile(ContainerAction.PAUSE, "Pause", Icons.Rounded.Pause, liveContainer, isCurrentScope, store, appModel, Modifier.weight(1f))
                    ContainerActionTile(ContainerAction.UNPAUSE, "Resume", Icons.Rounded.PlayArrow, liveContainer, isCurrentScope, store, appModel, Modifier.weight(1f))
                    Spacer(Modifier.weight(1f))
                }
            }

            // Quick links: Shell & Logs
            DockClickableSurface(
                onClick = { onOpenShell(liveContainer.id, liveContainer.name) },
                enabled = isCurrentScope && liveContainer.canOpenShell,
                shape = RoundedCornerShape(12.dp),
                backgroundColor = DockColors.CardSurface,
                borderColor = DockColors.Hairline,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    DockIcon(Icons.Rounded.Terminal, tint = DockColors.TextPrimary, size = 19.dp)
                    Spacer(Modifier.width(12.dp))
                    DockText("Open Shell", style = DockTypography.Headline, modifier = Modifier.weight(1f))
                    DockChevron()
                }
            }

            DockClickableSurface(
                onClick = { onOpenLogs(liveContainer.id, liveContainer.name) },
                enabled = isCurrentScope,
                shape = RoundedCornerShape(12.dp),
                backgroundColor = DockColors.CardSurface,
                borderColor = DockColors.Hairline,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    DockIcon(Icons.AutoMirrored.Rounded.Notes, tint = DockColors.TextPrimary, size = 19.dp)
                    Spacer(Modifier.width(12.dp))
                    DockText("View Logs", style = DockTypography.Headline, modifier = Modifier.weight(1f))
                    DockChevron()
                }
            }

            // Ports Card
            DockCard {
                DockText("Ports", style = DockTypography.Headline)
                Spacer(Modifier.height(10.dp))
                ExposedPortsSection(portAccesses = portAccesses, emptyText = "No ports") { url ->
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                }
            }

            DetailsInfoCard("Networks", liveContainer.networkSummary.ifEmpty { "No networks" })
            DetailsInfoCard("Command", liveContainer.command ?: "No command")
            DetailsInfoCard("System Container", liveContainer.systemContainer ?: "No")
        }
    }

    if (showUpdateConfirm) {
        DockConfirmDialog(
            title = "Update container?",
            message = "Dockhand pulls the newer image and recreates the container with its current settings.",
            confirmTitle = "Update",
            onConfirm = {
                showUpdateConfirm = false
                coroutineScope.launch { store.update(liveContainer, appModel) }
            },
            onDismiss = { showUpdateConfirm = false }
        )
    }
}

@Composable
private fun ContainerActionTile(
    action: ContainerAction,
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    container: DockhandContainer,
    isCurrentScope: Boolean,
    store: ContainersStore,
    appModel: AppModel,
    modifier: Modifier
) {
    val scope = rememberCoroutineScope()
    DockActionGridTile(
        title = title,
        icon = icon,
        enabled = isCurrentScope && container.canPerform(action) && store.activeActionId == null,
        isLoading = store.isRunning(action, container.id),
        onClick = { scope.launch { store.run(action, container, appModel) } },
        modifier = modifier
    )
}

@Composable
fun ExposedPortsSection(
    portAccesses: List<PublishedPortAccess>,
    emptyText: String,
    onOpenUrl: (String) -> Unit
) {
    if (portAccesses.isEmpty()) {
        DockText(emptyText, color = DockColors.TextSecondary)
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            portAccesses.chunked(2).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    row.forEach { access ->
                        val url = access.destinationUrl
                        DockClickableSurface(
                            onClick = { if (url != null) onOpenUrl(url) },
                            enabled = url != null,
                            shape = RoundedCornerShape(8.dp),
                            backgroundColor = DockColors.InnerSurface,
                            borderColor = DockColors.Hairline,
                            modifier = Modifier.weight(1f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                DockIcon(
                                    imageVector = if (url != null) Icons.Rounded.OpenInBrowser else Icons.Rounded.Lan,
                                    tint = if (url != null) DockColors.Blue else DockColors.TextSecondary,
                                    size = 15.dp
                                )
                                DockText(
                                    text = access.label,
                                    style = DockTypography.Footnote.copy(fontWeight = FontWeight.Medium),
                                    color = if (url != null) DockColors.TextPrimary else DockColors.TextSecondary,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
fun DetailsInfoCard(title: String, value: String) {
    DockCard {
        DockText(title, style = DockTypography.Headline)
        Spacer(Modifier.height(6.dp))
        SelectionContainer {
            DockText(value, style = DockTypography.Subheadline, color = DockColors.TextSecondary)
        }
    }
}
