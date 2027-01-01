package com.dockhand.mobile.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Label
import androidx.compose.material.icons.automirrored.rounded.Notes
import androidx.compose.material.icons.automirrored.rounded.Send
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
import androidx.fragment.app.FragmentActivity
import com.dockhand.mobile.data.models.*
import com.dockhand.mobile.data.network.dockhandUserFacingMessage
import com.dockhand.mobile.state.AppLockManager
import com.dockhand.mobile.state.AppModel
import com.dockhand.mobile.state.StacksStore
import com.dockhand.mobile.ui.components.*
import com.dockhand.mobile.ui.theme.DockColors
import com.dockhand.mobile.ui.theme.DockTypography
import kotlinx.coroutines.launch

@Composable
fun StackDetailScreen(
    initialStack: StackSummary,
    scopeSnapshot: DockhandConnectionScope,
    appModel: AppModel,
    store: StacksStore,
    appLock: AppLockManager,
    onBack: () -> Unit,
    onOpenLogs: (id: String, name: String) -> Unit,
    onOpenShell: (id: String, name: String) -> Unit
) {
    val coroutineScope = rememberCoroutineScope()
    val context = LocalContext.current
    val activity = context as? FragmentActivity

    var editorDocument by remember { mutableStateOf<StackEditorDocument?>(null) }
    var envVariables by remember { mutableStateOf<List<StackEnvVariable>>(emptyList()) }
    var isLoadingDoc by remember { mutableStateOf(false) }
    var docError by remember { mutableStateOf<String?>(null) }

    var showRedeploySheet by remember { mutableStateOf(false) }
    var deployOptions by remember { mutableStateOf(StackDeployOptions()) }
    var showEditFilesSheet by remember { mutableStateOf(false) }
    var showTagManager by remember { mutableStateOf(false) }
    var showDownConfirm by remember { mutableStateOf(false) }
    var showDeleteSheet by remember { mutableStateOf(false) }

    val isCurrentScope = appModel.isCurrentScope(scopeSnapshot)
    val liveStack = if (isCurrentScope) store.stackNamed(initialStack.name) ?: initialStack else initialStack
    val visibleTags = store.tags.visible(liveStack)
    val envForPorts = appModel.environment(scopeSnapshot)

    LaunchedEffect(liveStack.name, appModel.connectionScopeId) {
        val baseUrl = appModel.normalizedBaseUrl ?: return@LaunchedEffect
        val envId = appModel.selectedEnvironment?.id ?: return@LaunchedEffect
        isLoadingDoc = true
        docError = null
        try {
            val svc = appModel.service(baseUrl)
            editorDocument = svc.fetchStackEditorDocument(liveStack.name, envId)
            if (liveStack.isGitStack) {
                envVariables = runCatching { svc.fetchStackEnvVariables(liveStack.name, envId) }.getOrDefault(emptyList())
            }
        } catch (e: Throwable) {
            docError = e.dockhandUserFacingMessage
        } finally {
            isLoadingDoc = false
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DockColors.Background)
    ) {
        DockDetailTopBar(
            title = liveStack.name,
            onBack = onBack,
            trailing = {
                DockCircleIconButton(
                    icon = Icons.AutoMirrored.Rounded.Label,
                    contentDescription = "Manage tags",
                    enabled = isCurrentScope,
                    onClick = { showTagManager = true }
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
            // Stack Hero Card (matches stacks.png!)
            DockCard {
                DockText(liveStack.name, style = DockTypography.Title2)
                Spacer(Modifier.height(4.dp))
                DockText(
                    liveStack.status.dockhandStateLabel,
                    style = DockTypography.Body,
                    color = DockColors.TextSecondary
                )
                editorDocument?.composePath?.takeIf { it.isNotBlank() }?.let { path ->
                    Spacer(Modifier.height(6.dp))
                    DockText(path, style = DockTypography.MonoSmall, color = DockColors.TextSecondary)
                }
                if (visibleTags.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    StackTagBadgesRow(visibleTags)
                }
            }

            if (!isCurrentScope) {
                DockStatusBanner(
                    "Server or environment changed. Go back and reopen this stack before running actions.",
                    DockColors.Orange,
                    DockColors.OrangeTintBg,
                    Icons.Rounded.Warning
                )
            }

            store.error?.let {
                DockStatusBanner(it, DockColors.Red, DockColors.RedTintBg, Icons.Rounded.Warning)
            } ?: store.actionMessageFor(liveStack.name)?.let {
                DockStatusBanner(it, DockColors.Green, DockColors.GreenTintBg, Icons.Rounded.CheckCircle)
            }

            // Stack actions 3x2 grid (exact match to stacks.png!)
            DockCard {
                DockText("Stack actions", style = DockTypography.Headline.copy(fontSize = 17.sp))
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    DockActionGridTile(
                        title = "Start",
                        icon = Icons.Rounded.PlayArrow,
                        enabled = isCurrentScope && liveStack.canPerform(StackAction.START) && !store.hasPendingAction,
                        isLoading = store.isRunning(StackAction.START, liveStack.name),
                        onClick = { coroutineScope.launch { store.run(StackAction.START, liveStack, appModel) } },
                        modifier = Modifier.weight(1f)
                    )
                    DockActionGridTile(
                        title = "Stop",
                        icon = Icons.Rounded.Stop,
                        enabled = isCurrentScope && liveStack.canPerform(StackAction.STOP) && !store.hasPendingAction,
                        isLoading = store.isRunning(StackAction.STOP, liveStack.name),
                        onClick = { coroutineScope.launch { store.run(StackAction.STOP, liveStack, appModel) } },
                        modifier = Modifier.weight(1f)
                    )
                    DockActionGridTile(
                        title = "Restart",
                        icon = Icons.Rounded.Refresh,
                        enabled = isCurrentScope && liveStack.canPerform(StackAction.RESTART) && !store.hasPendingAction,
                        isLoading = store.isRunning(StackAction.RESTART, liveStack.name),
                        onClick = { coroutineScope.launch { store.run(StackAction.RESTART, liveStack, appModel) } },
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    DockActionGridTile(
                        title = "Down",
                        icon = Icons.Rounded.ArrowDownward,
                        enabled = isCurrentScope && liveStack.canPerform(StackAction.DOWN) && !store.hasPendingAction,
                        isLoading = store.isRunning(StackAction.DOWN, liveStack.name),
                        onClick = { showDownConfirm = true },
                        modifier = Modifier.weight(1f)
                    )
                    DockActionGridTile(
                        title = "Redeploy",
                        icon = Icons.AutoMirrored.Rounded.Send,
                        prominent = true,
                        enabled = isCurrentScope && !store.hasPendingAction,
                        isLoading = store.isRunning(StackAction.REDEPLOY, liveStack.name),
                        onClick = { showRedeploySheet = true },
                        modifier = Modifier.weight(1f)
                    )
                    DockActionGridTile(
                        title = "Delete",
                        icon = Icons.Rounded.DeleteOutline,
                        destructive = true,
                        enabled = isCurrentScope && !store.hasPendingAction,
                        isLoading = store.isDeleting(liveStack.name),
                        onClick = { showDeleteSheet = true },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Compose & .env Card
            DockCard {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.weight(1f)) {
                        DockText("Compose & .env", style = DockTypography.Headline.copy(fontSize = 17.sp))
                        DockText(
                            if (liveStack.isGitStack) "Managed via Git repository" else "Validate and edit stack files",
                            style = DockTypography.Footnote
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    if (isLoadingDoc) {
                        DockSpinner(size = 18.dp)
                    } else {
                        DockPillButton(
                            text = if (liveStack.isGitStack) "View" else "Edit",
                            icon = Icons.Rounded.Edit,
                            enabled = isCurrentScope && editorDocument != null,
                            onClick = { showEditFilesSheet = true },
                            modifier = Modifier.height(38.dp)
                        )
                    }
                }
                docError?.let {
                    Spacer(Modifier.height(8.dp))
                    DockText(it, style = DockTypography.Footnote, color = DockColors.Red)
                }
                if (liveStack.isGitStack && envVariables.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    DockHairlineDivider()
                    Spacer(Modifier.height(10.dp))
                    DockText("Environment variables (${envVariables.size})", style = DockTypography.Caption)
                    Spacer(Modifier.height(6.dp))
                    envVariables.forEach { v ->
                        Row(modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                            DockText(v.key, style = DockTypography.MonoSmall, color = DockColors.Blue, modifier = Modifier.weight(1f))
                            DockText(
                                if (v.isSecret) "••••••••" else v.value,
                                style = DockTypography.MonoSmall,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            // Containers Card (exact match to stacks.png!)
            DockCard {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    DockText("Containers", style = DockTypography.Headline.copy(fontSize = 17.sp), modifier = Modifier.weight(1f))
                    DockText(liveStack.servicesCount.servicesText(), style = DockTypography.Footnote)
                }
                Spacer(Modifier.height(12.dp))
                if (liveStack.containerDetails.isEmpty()) {
                    DockText("No containers in this stack", color = DockColors.TextSecondary)
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        liveStack.containerDetails.forEach { container ->
                            StackServiceCard(
                                container = container,
                                environment = envForPorts,
                                stackName = liveStack.name,
                                isCurrentScope = isCurrentScope,
                                store = store,
                                appModel = appModel,
                                onOpenLogs = { onOpenLogs(container.id, container.name) },
                                onOpenShell = { onOpenShell(container.id, container.name) },
                                onOpenUrl = { url ->
                                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showDownConfirm) {
        DockConfirmDialog(
            title = "Bring stack down?",
            message = "This stops and removes all containers and networks created by ${liveStack.name}.",
            confirmTitle = "Bring down",
            isDestructive = true,
            onConfirm = {
                showDownConfirm = false
                coroutineScope.launch {
                    if (appLock.authorizeSensitiveAction(activity) && appModel.isCurrentScope(scopeSnapshot)) {
                        store.run(StackAction.DOWN, liveStack, appModel)
                    }
                }
            },
            onDismiss = { showDownConfirm = false }
        )
    }

    if (showDeleteSheet) {
        DockActionMenuSheet(
            title = "Delete ${liveStack.name}?",
            onDismiss = { showDeleteSheet = false }
        ) {
            DockText(
                "This permanently removes the stack from Dockhand.",
                style = DockTypography.Footnote,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
            )
            DockMenuItem(
                title = "Delete stack (keep volumes)",
                icon = Icons.Rounded.DeleteOutline,
                destructive = true,
                onClick = {
                    showDeleteSheet = false
                    coroutineScope.launch {
                        if (appLock.authorizeSensitiveAction(activity) && appModel.isCurrentScope(scopeSnapshot)) {
                            if (store.deleteStack(liveStack, appModel, deleteVolumes = false)) onBack()
                        }
                    }
                }
            )
            DockHairlineDivider(startIndent = 18.dp)
            DockMenuItem(
                title = "Delete stack and volumes",
                icon = Icons.Rounded.DeleteForever,
                destructive = true,
                onClick = {
                    showDeleteSheet = false
                    coroutineScope.launch {
                        if (appLock.authorizeSensitiveAction(activity) && appModel.isCurrentScope(scopeSnapshot)) {
                            if (store.deleteStack(liveStack, appModel, deleteVolumes = true)) onBack()
                        }
                    }
                }
            )
        }
    }

    if (showRedeploySheet) {
        StackRedeploySheet(
            stackName = liveStack.name,
            isGitStack = liveStack.isGitStack,
            options = deployOptions,
            onOptionsChange = { deployOptions = it },
            store = store,
            canDeploy = isCurrentScope && !store.hasPendingAction,
            onDeploy = {
                coroutineScope.launch {
                    store.redeploy(liveStack, appModel, deployOptions)
                }
            },
            onDismiss = { showRedeploySheet = false }
        )
    }

    val doc = editorDocument
    if (showEditFilesSheet && doc != null) {
        EditStackFilesSheet(
            stackName = liveStack.name,
            readOnly = liveStack.isGitStack,
            document = doc,
            appModel = appModel,
            onSaved = { updated ->
                editorDocument = updated
                showEditFilesSheet = false
            },
            onDismiss = { showEditFilesSheet = false }
        )
    }

    if (showTagManager) {
        StackTagsSheet(
            appModel = appModel,
            store = store,
            appLock = appLock,
            scopeSnapshot = scopeSnapshot,
            stack = liveStack,
            onDismiss = { showTagManager = false }
        )
    }
}

@Composable
private fun StackServiceCard(
    container: StackContainerDetail,
    environment: DockhandEnvironment?,
    stackName: String,
    isCurrentScope: Boolean,
    store: StacksStore,
    appModel: AppModel,
    onOpenLogs: () -> Unit,
    onOpenShell: () -> Unit,
    onOpenUrl: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    val shape = RoundedCornerShape(10.dp)
    val isRunning = container.state.normalizedDockhandState == "running"

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(DockColors.InnerSurface)
            .border(1.dp, DockColors.Hairline, shape)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            DockContainerIcon(
                image = container.image,
                name = container.name,
                appModel = appModel,
                size = 28.dp
            )
            Column(modifier = Modifier.weight(1f)) {
                DockText(container.name, style = DockTypography.Headline)
                if (container.service.isNotEmpty()) {
                    DockText(container.service, style = DockTypography.Subheadline, color = DockColors.TextSecondary)
                }
            }
            DockText(
                container.state.dockhandStateLabel.uppercase(),
                style = DockTypography.Caption.copy(fontWeight = FontWeight.Bold),
                color = if (isRunning) DockColors.Green else DockColors.TextSecondary
            )
        }

        DockText(container.image, style = DockTypography.Subheadline, color = DockColors.TextSecondary, maxLines = 1)

        val meta = buildString {
            append(container.primaryPortLabel)
            if (container.networkSummary.isNotEmpty()) {
                append("  ")
                append(container.networkSummary)
            }
        }
        DockText(meta, style = DockTypography.Footnote, color = DockColors.TextSecondary, maxLines = 1)
        DockText(container.status, style = DockTypography.Footnote, color = DockColors.TextSecondary)

        val accesses = container.publishedPortAccesses(environment)
        if (accesses.isNotEmpty()) {
            ExposedPortsSection(portAccesses = accesses, emptyText = "", onOpenUrl = onOpenUrl)
        }

        Spacer(Modifier.height(2.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            DockActionGridTile(
                title = "Start",
                icon = Icons.Rounded.PlayArrow,
                enabled = isCurrentScope && container.canPerform(ContainerAction.START) && !store.hasPendingAction,
                isLoading = store.isRunning(ContainerAction.START, container.id),
                onClick = { scope.launch { store.runContainerAction(ContainerAction.START, container, stackName, appModel) } },
                modifier = Modifier.weight(1f)
            )
            DockActionGridTile(
                title = "Stop",
                icon = Icons.Rounded.Stop,
                enabled = isCurrentScope && container.canPerform(ContainerAction.STOP) && !store.hasPendingAction,
                isLoading = store.isRunning(ContainerAction.STOP, container.id),
                onClick = { scope.launch { store.runContainerAction(ContainerAction.STOP, container, stackName, appModel) } },
                modifier = Modifier.weight(1f)
            )
            DockActionGridTile(
                title = "Restart",
                icon = Icons.Rounded.Refresh,
                enabled = isCurrentScope && container.canPerform(ContainerAction.RESTART) && !store.hasPendingAction,
                isLoading = store.isRunning(ContainerAction.RESTART, container.id),
                onClick = { scope.launch { store.runContainerAction(ContainerAction.RESTART, container, stackName, appModel) } },
                modifier = Modifier.weight(1f)
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            DockActionGridTile(
                title = "Pause",
                icon = Icons.Rounded.Pause,
                enabled = isCurrentScope && container.canPerform(ContainerAction.PAUSE) && !store.hasPendingAction,
                isLoading = store.isRunning(ContainerAction.PAUSE, container.id),
                onClick = { scope.launch { store.runContainerAction(ContainerAction.PAUSE, container, stackName, appModel) } },
                modifier = Modifier.weight(1f)
            )
            DockActionGridTile(
                title = "Resume",
                icon = Icons.Rounded.PlayArrow,
                enabled = isCurrentScope && container.canPerform(ContainerAction.UNPAUSE) && !store.hasPendingAction,
                isLoading = store.isRunning(ContainerAction.UNPAUSE, container.id),
                onClick = { scope.launch { store.runContainerAction(ContainerAction.UNPAUSE, container, stackName, appModel) } },
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.weight(1f))
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            DockPillButton(
                text = "Shell",
                icon = Icons.Rounded.Terminal,
                enabled = isCurrentScope && container.canOpenShell,
                onClick = onOpenShell,
                modifier = Modifier.weight(1f).height(40.dp)
            )
            DockPillButton(
                text = "Logs",
                icon = Icons.AutoMirrored.Rounded.Notes,
                enabled = isCurrentScope,
                onClick = onOpenLogs,
                modifier = Modifier.weight(1f).height(40.dp)
            )
        }
    }
}
