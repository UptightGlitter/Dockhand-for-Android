package com.dockhand.mobile.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.dockhand.mobile.data.models.*
import com.dockhand.mobile.data.network.dockhandUserFacingMessage
import com.dockhand.mobile.state.AppModel
import com.dockhand.mobile.state.StackRedeployStatus
import com.dockhand.mobile.state.StacksStore
import com.dockhand.mobile.ui.components.*
import com.dockhand.mobile.ui.theme.DockColors
import com.dockhand.mobile.ui.theme.DockTypography
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class StackFileTab(val title: String) {
    COMPOSE("compose.yaml"),
    ENV(".env")
}

@Composable
fun StackRedeploySheet(
    stackName: String,
    isGitStack: Boolean,
    options: StackDeployOptions,
    onOptionsChange: (StackDeployOptions) -> Unit,
    store: StacksStore,
    canDeploy: Boolean,
    onDeploy: () -> Unit,
    onDismiss: () -> Unit
) {
    var elapsedSec by remember { mutableIntStateOf(0) }
    LaunchedEffect(store.redeployStatus, store.redeployStartedAtMs) {
        while (store.redeployStatus == StackRedeployStatus.DEPLOYING) {
            val start = store.redeployStartedAtMs ?: System.currentTimeMillis()
            elapsedSec = ((System.currentTimeMillis() - start) / 1000L).toInt().coerceAtLeast(0)
            delay(500)
        }
    }

    DockSheetDialog(
        title = "Redeploy $stackName",
        onDismiss = onDismiss
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (!isGitStack) {
                DockCard {
                    ToggleRow("Pull images", options.pull) { onOptionsChange(options.copy(pull = it)) }
                    DockHairlineDivider(Modifier.padding(vertical = 10.dp))
                    ToggleRow("Build images", options.build) { onOptionsChange(options.copy(build = it)) }
                    DockHairlineDivider(Modifier.padding(vertical = 10.dp))
                    ToggleRow("Force recreate", options.forceRecreate) { onOptionsChange(options.copy(forceRecreate = it)) }
                }
            } else {
                DockCard {
                    DockText(
                        "Git stack deployments use the options saved in Git settings.",
                        style = DockTypography.Footnote
                    )
                }
            }

            DockPillButton(
                text = if (store.redeployStatus == StackRedeployStatus.DEPLOYING) "Deploying… (${elapsedSec}s)" else "Redeploy",
                icon = Icons.AutoMirrored.Rounded.Send,
                isLoading = store.redeployStatus == StackRedeployStatus.DEPLOYING,
                enabled = canDeploy && store.redeployStatus != StackRedeployStatus.DEPLOYING,
                onClick = onDeploy,
                backgroundColor = DockColors.Blue,
                contentColor = Color.White,
                borderColor = Color.Transparent,
                modifier = Modifier.fillMaxWidth()
            )

            if (store.redeployStatus != StackRedeployStatus.IDLE) {
                val (bannerColor, bannerBg, bannerText) = when (store.redeployStatus) {
                    StackRedeployStatus.DEPLOYING -> Triple(DockColors.Blue, DockColors.BlueTintBg, "Deploying… (${elapsedSec}s) — You can close this console without stopping the deployment.")
                    StackRedeployStatus.COMPLETE -> Triple(DockColors.Green, DockColors.GreenTintBg, "Redeploy completed")
                    StackRedeployStatus.FAILED -> Triple(DockColors.Red, DockColors.RedTintBg, store.redeployError ?: "Redeploy failed")
                    StackRedeployStatus.MONITORING_LOST -> Triple(DockColors.Orange, DockColors.OrangeTintBg, store.redeployError ?: "Progress unavailable")
                    else -> Triple(DockColors.TextSecondary, DockColors.InnerSurface, "Stopped")
                }
                DockStatusBanner(bannerText, bannerColor, bannerBg)
            }

            if (store.redeployOutput.isNotEmpty() || store.redeploySteps.isNotEmpty()) {
                DockCard(backgroundColor = Color(0xFF0A0A0C)) {
                    DockText("Compose output", style = DockTypography.Caption)
                    Spacer(Modifier.height(8.dp))
                    SelectionContainer {
                        DockText(
                            text = (store.redeployOutput.ifEmpty { store.redeploySteps }).joinToString("\n"),
                            style = DockTypography.MonoSmall,
                            color = Color(0xFFE5E5EA)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun EditStackFilesSheet(
    stackName: String,
    readOnly: Boolean,
    document: StackEditorDocument,
    appModel: AppModel,
    onSaved: (StackEditorDocument) -> Unit,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var activeTab by remember { mutableStateOf(StackFileTab.COMPOSE) }
    var composeText by remember { mutableStateOf(document.composeContent) }
    var envText by remember { mutableStateOf(document.envContent) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    DockSheetDialog(
        title = stackName,
        onDismiss = { if (!saving) onDismiss() },
        leadingText = "Cancel",
        onLeading = { if (!saving) onDismiss() },
        trailingText = if (readOnly) null else if (saving) "Saving…" else "Save",
        trailingEnabled = !saving && !readOnly,
        onTrailing = {
            if (saving || readOnly) return@DockSheetDialog
            error = null
            try {
                StackEditorValidator.validateCompose(composeText)
                StackEditorValidator.validateEnv(envText)
            } catch (e: IllegalArgumentException) {
                error = e.message
                return@DockSheetDialog
            }
            val baseUrl = appModel.normalizedBaseUrl ?: return@DockSheetDialog
            val envId = appModel.selectedEnvironment?.id ?: return@DockSheetDialog
            saving = true
            scope.launch {
                try {
                    val svc = appModel.service(baseUrl)
                    svc.updateStackCompose(
                        name = stackName,
                        environmentId = envId,
                        content = composeText,
                        composePath = document.composePath,
                        envPath = document.envPath ?: document.suggestedEnvPath
                    )
                    if (envText != document.envContent || !document.noEnvFile) {
                        svc.updateStackEnvFile(stackName, envId, envText)
                    }
                    onSaved(document.copy(composeContent = composeText, envContent = envText))
                } catch (e: Throwable) {
                    error = e.dockhandUserFacingMessage
                } finally {
                    saving = false
                }
            }
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            DockSegmentedControl(
                options = StackFileTab.entries,
                selected = activeTab,
                label = { it.title },
                onSelect = { activeTab = it }
            )

            error?.let {
                DockStatusBanner(it, DockColors.Red, DockColors.RedTintBg, Icons.Rounded.Warning)
            }

            val codeShape = RoundedCornerShape(16.dp)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clip(codeShape)
                    .background(Color(0xFF0C0C0E))
                    .border(1.dp, DockColors.Hairline, codeShape)
                    .verticalScroll(rememberScrollState())
            ) {
                DockTextField(
                    value = if (activeTab == StackFileTab.COMPOSE) composeText else envText,
                    onValueChange = {
                        if (!readOnly) {
                            if (activeTab == StackFileTab.COMPOSE) composeText = it else envText = it
                        }
                    },
                    placeholder = if (activeTab == StackFileTab.COMPOSE) "services:\n  app:\n    image: nginx:latest" else "KEY=value",
                    singleLine = false,
                    minLines = 18,
                    enabled = !readOnly && !saving,
                    textStyle = DockTypography.Mono,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
fun CreateStackSheet(
    appModel: AppModel,
    store: StacksStore,
    scopeSnapshot: DockhandConnectionScope,
    onDismiss: () -> Unit,
    onCreated: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("") }
    var activeTab by remember { mutableStateOf(StackFileTab.COMPOSE) }
    var composeText by remember { mutableStateOf("services:\n  app:\n    image: nginx:alpine\n") }
    var envText by remember { mutableStateOf("") }
    var deployImmediately by remember { mutableStateOf(true) }
    var options by remember { mutableStateOf(StackDeployOptions()) }
    var stackAlreadySaved by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    DockSheetDialog(
        title = "New Stack",
        onDismiss = { if (!busy) onDismiss() },
        leadingText = "Cancel",
        onLeading = { if (!busy) onDismiss() },
        trailingText = if (busy) "Working…" else if (stackAlreadySaved) "Retry Deploy" else if (deployImmediately) "Create & Deploy" else "Save",
        trailingEnabled = !busy && name.trim().isNotEmpty(),
        onTrailing = {
            if (busy) return@DockSheetDialog
            val trimmedName = name.trim()
            error = null
            if (!stackAlreadySaved) {
                try {
                    StackEditorValidator.validateNewStack(
                        name = trimmedName,
                        compose = composeText,
                        env = envText,
                        existingNames = store.stacks.map { it.name }
                    )
                } catch (e: IllegalArgumentException) {
                    error = e.message
                    return@DockSheetDialog
                }
            }
            val baseUrl = appModel.normalizedBaseUrl ?: return@DockSheetDialog
            val envId = scopeSnapshot.environmentId ?: return@DockSheetDialog
            busy = true
            scope.launch {
                try {
                    val svc = appModel.service(baseUrl)
                    if (!stackAlreadySaved) {
                        svc.createStack(trimmedName, composeText, envText, envId)
                        stackAlreadySaved = true
                        store.load(appModel)
                    }
                    if (deployImmediately) {
                        store.deployCreatedStack(trimmedName, appModel, scopeSnapshot, options)
                    }
                    onCreated(trimmedName)
                } catch (e: Throwable) {
                    error = e.dockhandUserFacingMessage
                } finally {
                    busy = false
                }
            }
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            DockTextField(
                value = name,
                onValueChange = { if (!stackAlreadySaved) name = it.lowercase() },
                label = "Stack name",
                placeholder = "my-stack",
                enabled = !busy && !stackAlreadySaved
            )

            DockSegmentedControl(
                options = StackFileTab.entries,
                selected = activeTab,
                label = { it.title },
                onSelect = { activeTab = it }
            )

            DockTextField(
                value = if (activeTab == StackFileTab.COMPOSE) composeText else envText,
                onValueChange = {
                    if (!stackAlreadySaved) {
                        if (activeTab == StackFileTab.COMPOSE) composeText = it else envText = it
                    }
                },
                placeholder = if (activeTab == StackFileTab.COMPOSE) "services:\n  app:\n    image: nginx:alpine" else "KEY=value",
                singleLine = false,
                minLines = 10,
                enabled = !busy && !stackAlreadySaved,
                textStyle = DockTypography.Mono
            )

            DockCard {
                ToggleRow("Start stack after creating", deployImmediately) { deployImmediately = it }
                if (deployImmediately) {
                    DockHairlineDivider(Modifier.padding(vertical = 10.dp))
                    ToggleRow("Pull images", options.pull) { options = options.copy(pull = it) }
                    DockHairlineDivider(Modifier.padding(vertical = 10.dp))
                    ToggleRow("Build images", options.build) { options = options.copy(build = it) }
                    DockHairlineDivider(Modifier.padding(vertical = 10.dp))
                    ToggleRow("Force recreate", options.forceRecreate) { options = options.copy(forceRecreate = it) }
                }
            }

            if (stackAlreadySaved && error != null) {
                DockStatusBanner(
                    "Stack was saved. You can retry deployment without recreating it.",
                    DockColors.Blue,
                    DockColors.BlueTintBg,
                    Icons.Rounded.CheckCircle
                )
            }

            error?.let {
                DockStatusBanner(it, DockColors.Red, DockColors.RedTintBg, Icons.Rounded.Warning)
            }

            if (store.redeployOutput.isNotEmpty()) {
                DockCard(backgroundColor = Color(0xFF0A0A0C)) {
                    DockText(store.redeployOutput.joinToString("\n"), style = DockTypography.MonoSmall)
                }
            }
        }
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        DockText(label, style = DockTypography.Body, modifier = Modifier.weight(1f))
        DockToggle(checked = checked, onCheckedChange = onCheckedChange)
    }
}
