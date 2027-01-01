package com.dockhand.mobile.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.dockhand.mobile.R
import com.dockhand.mobile.data.models.ContainerListFilter
import com.dockhand.mobile.data.models.DockhandConnectionScope
import com.dockhand.mobile.data.models.DockhandContainer
import com.dockhand.mobile.data.models.ImageSummary
import com.dockhand.mobile.data.models.StackSummary
import com.dockhand.mobile.state.*
import com.dockhand.mobile.ui.components.*
import com.dockhand.mobile.ui.theme.DockColors
import com.dockhand.mobile.ui.theme.DockTypography
import kotlinx.coroutines.launch

private sealed interface DetailRoute {
    data object Updates : DetailRoute
    data object Volumes : DetailRoute
    data object Networks : DetailRoute
    data object Events : DetailRoute
    data object Backups : DetailRoute
    data class ContainerDetail(val container: DockhandContainer, val scope: DockhandConnectionScope) : DetailRoute
    data class StackDetail(val stack: StackSummary, val scope: DockhandConnectionScope) : DetailRoute
    data class ImageDetail(val image: ImageSummary, val scope: DockhandConnectionScope) : DetailRoute
    data class ContainerLogs(val containerId: String, val containerName: String, val scope: DockhandConnectionScope) : DetailRoute
    data class ContainerShell(val containerId: String, val containerName: String, val scope: DockhandConnectionScope) : DetailRoute
}

@Composable
fun DockhandRootScreen(
    appModel: AppModel,
    appLock: AppLockManager
) {
    val coroutineScope = rememberCoroutineScope()
    val activity = LocalContext.current as? FragmentActivity

    var selectedTab by remember {
        mutableStateOf(if (appModel.serverProfiles.isEmpty()) DockhandTab.SETTINGS else DockhandTab.DASHBOARD)
    }

    val dashboardStore = remember { DashboardStore() }
    val containersStore = remember { ContainersStore() }
    val stacksStore = remember { StacksStore() }
    val imagesStore = remember { ImagesStore() }
    val backupsStore = remember { BackupsStore() }

    var requestedContainerFilter by remember { mutableStateOf<ContainerListFilter>(ContainerListFilter.All) }
    var containerFilterRevision by remember { mutableIntStateOf(0) }

    // Per-tab back stacks so each tab preserves its own navigation stack just like iOS TabView + NavigationStack.
    val tabStacks = remember {
        mutableStateMapOf<DockhandTab, List<DetailRoute>>(
            DockhandTab.DASHBOARD to emptyList(),
            DockhandTab.CONTAINERS to emptyList(),
            DockhandTab.STACKS to emptyList(),
            DockhandTab.IMAGES to emptyList(),
            DockhandTab.SETTINGS to emptyList()
        )
    }

    fun currentStack(): List<DetailRoute> = tabStacks[selectedTab].orEmpty()
    fun push(route: DetailRoute) {
        tabStacks[selectedTab] = currentStack() + route
    }
    fun pop() {
        val stack = currentStack()
        if (stack.isNotEmpty()) {
            tabStacks[selectedTab] = stack.dropLast(1)
        }
    }

    LaunchedEffect(Unit) {
        appModel.bootstrap()
    }

    val activeStack = currentStack()
    val topDetail = activeStack.lastOrNull()

    BackHandler(enabled = activeStack.isNotEmpty() || selectedTab != DockhandTab.DASHBOARD) {
        if (activeStack.isNotEmpty()) {
            pop()
        } else if (selectedTab != DockhandTab.DASHBOARD) {
            selectedTab = DockhandTab.DASHBOARD
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(DockColors.Background)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clipToBounds()
            ) {
                if (topDetail != null) {
                    when (topDetail) {
                        DetailRoute.Updates -> DashboardUpdatesDetailScreen(appModel, onBack = { pop() })
                        DetailRoute.Volumes -> DashboardVolumesDetailScreen(appModel, onBack = { pop() })
                        DetailRoute.Networks -> DashboardNetworksDetailScreen(appModel, onBack = { pop() })
                        DetailRoute.Events -> DashboardEventsDetailScreen(appModel, onBack = { pop() })
                        DetailRoute.Backups -> BackupsScreen(appModel, backupsStore, onBack = { pop() })
                        is DetailRoute.ContainerDetail -> ContainerDetailScreen(
                            initialContainer = topDetail.container,
                            scopeSnapshot = topDetail.scope,
                            appModel = appModel,
                            store = containersStore,
                            onBack = { pop() },
                            onOpenLogs = { id, name -> push(DetailRoute.ContainerLogs(id, name, topDetail.scope)) },
                            onOpenShell = { id, name -> push(DetailRoute.ContainerShell(id, name, topDetail.scope)) }
                        )
                        is DetailRoute.StackDetail -> StackDetailScreen(
                            initialStack = topDetail.stack,
                            scopeSnapshot = topDetail.scope,
                            appModel = appModel,
                            store = stacksStore,
                            appLock = appLock,
                            onBack = { pop() },
                            onOpenLogs = { id, name -> push(DetailRoute.ContainerLogs(id, name, topDetail.scope)) },
                            onOpenShell = { id, name -> push(DetailRoute.ContainerShell(id, name, topDetail.scope)) }
                        )
                        is DetailRoute.ImageDetail -> ImageDetailScreen(
                            initialImage = topDetail.image,
                            scopeSnapshot = topDetail.scope,
                            appModel = appModel,
                            store = imagesStore,
                            appLock = appLock,
                            onBack = { pop() }
                        )
                        is DetailRoute.ContainerLogs -> ContainerLogsScreen(
                            containerId = topDetail.containerId,
                            containerName = topDetail.containerName,
                            scopeSnapshot = topDetail.scope,
                            appModel = appModel,
                            onBack = { pop() }
                        )
                        is DetailRoute.ContainerShell -> ContainerShellScreen(
                            containerId = topDetail.containerId,
                            containerName = topDetail.containerName,
                            scopeSnapshot = topDetail.scope,
                            appModel = appModel,
                            appLock = appLock,
                            onBack = { pop() }
                        )
                    }
                } else {
                    when (selectedTab) {
                        DockhandTab.DASHBOARD -> DashboardScreen(
                            appModel = appModel,
                            store = dashboardStore,
                            backupsStore = backupsStore,
                            onOpenSettings = { selectedTab = DockhandTab.SETTINGS },
                            onOpenContainers = { filter ->
                                requestedContainerFilter = filter
                                containerFilterRevision++
                                tabStacks[DockhandTab.CONTAINERS] = emptyList()
                                selectedTab = DockhandTab.CONTAINERS
                            },
                            onOpenStacks = { selectedTab = DockhandTab.STACKS },
                            onOpenImages = { selectedTab = DockhandTab.IMAGES },
                            onOpenUpdates = { push(DetailRoute.Updates) },
                            onOpenVolumes = { push(DetailRoute.Volumes) },
                            onOpenNetworks = { push(DetailRoute.Networks) },
                            onOpenEvents = { push(DetailRoute.Events) },
                            onOpenBackups = { push(DetailRoute.Backups) }
                        )
                        DockhandTab.CONTAINERS -> ContainersScreen(
                            appModel = appModel,
                            store = containersStore,
                            requestedFilter = requestedContainerFilter,
                            filterRevision = containerFilterRevision,
                            onSelectContainer = { container ->
                                push(DetailRoute.ContainerDetail(container, appModel.connectionScope))
                            }
                        )
                        DockhandTab.STACKS -> StacksScreen(
                            appModel = appModel,
                            store = stacksStore,
                            appLock = appLock,
                            onSelectStack = { stack ->
                                push(DetailRoute.StackDetail(stack, appModel.connectionScope))
                            }
                        )
                        DockhandTab.IMAGES -> ImagesScreen(
                            appModel = appModel,
                            store = imagesStore,
                            appLock = appLock,
                            onSelectImage = { image ->
                                push(DetailRoute.ImageDetail(image, appModel.connectionScope))
                            }
                        )
                        DockhandTab.SETTINGS -> SettingsScreen(
                            appModel = appModel,
                            appLock = appLock
                        )
                    }
                }
            }

            // Hide docked bottom bar only inside full-screen interactive shell so keyboard + input bar have full height.
            if (topDetail !is DetailRoute.ContainerShell) {
                FloatingPillTabBar(
                    selectedTab = selectedTab,
                    onSelect = { tab ->
                        if (tab == selectedTab) {
                            tabStacks[tab] = emptyList()
                        } else {
                            selectedTab = tab
                        }
                    }
                )
            }
        }

        // Biometric App Lock / App Switcher Privacy Cover
        if (appLock.isCovered) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(DockColors.Background),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.padding(32.dp)
                ) {
                    Image(
                        painter = painterResource(R.drawable.ic_launcher_foreground),
                        contentDescription = "Dockhand",
                        modifier = Modifier.size(96.dp)
                    )
                    DockText("Dockhand Locked", style = DockTypography.Title2)
                    if (appLock.isLocked) {
                        DockPillButton(
                            text = "Unlock",
                            icon = Icons.Rounded.LockOpen,
                            onClick = {
                                if (activity != null) {
                                    coroutineScope.launch { appLock.unlock(activity) }
                                }
                            },
                            backgroundColor = DockColors.Blue,
                            contentColor = Color.White,
                            borderColor = Color.Transparent,
                            modifier = Modifier.width(200.dp)
                        )
                    }
                }
            }
        }
    }
}
