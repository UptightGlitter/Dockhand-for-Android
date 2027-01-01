package com.dockhand.mobile.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.dockhand.mobile.data.models.DockhandConnectionScope
import com.dockhand.mobile.state.AppLockManager
import com.dockhand.mobile.state.AppModel
import com.dockhand.mobile.state.ContainerShellStatus
import com.dockhand.mobile.state.ContainerShellStore
import com.dockhand.mobile.ui.components.*
import com.dockhand.mobile.ui.theme.DockColors
import com.dockhand.mobile.ui.theme.DockTypography
import kotlinx.coroutines.launch

@Composable
fun ContainerShellScreen(
    containerId: String,
    containerName: String,
    scopeSnapshot: DockhandConnectionScope,
    appModel: AppModel,
    appLock: AppLockManager,
    onBack: () -> Unit
) {
    val coroutineScope = rememberCoroutineScope()
    val store = remember { ContainerShellStore(coroutineScope) }
    val activity = LocalContext.current as? FragmentActivity
    val isCurrentScope = appModel.isCurrentScope(scopeSnapshot)
    var authorized by remember { mutableStateOf(!appLock.protectsSensitiveActions) }
    var showShellMenu by remember { mutableStateOf(false) }
    var showUserMenu by remember { mutableStateOf(false) }
    var commandLine by remember { mutableStateOf("") }
    val terminalScroll = rememberScrollState()

    DisposableEffect(Unit) {
        onDispose { store.disconnect() }
    }

    LaunchedEffect(containerId) {
        store.configure(containerId, scopeSnapshot, appModel)
        if (!authorized) {
            authorized = appLock.authorizeSensitiveAction(activity)
            if (!authorized) {
                onBack()
                return@LaunchedEffect
            }
        }
        if (isCurrentScope) {
            store.detectShells(containerId, appModel)
            store.connect(containerId, containerName, appModel)
        }
    }

    LaunchedEffect(store.terminalText) {
        terminalScroll.scrollTo(terminalScroll.maxValue)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DockColors.Background)
            .imePadding()
    ) {
        DockDetailTopBar(
            title = containerName,
            onBack = {
                store.disconnect()
                onBack()
            },
            trailing = {
                DockCircleIconButton(
                    icon = Icons.Rounded.DeleteSweep,
                    contentDescription = "Clear",
                    onClick = { store.clear() }
                )
                DockCircleIconButton(
                    icon = Icons.Rounded.Refresh,
                    contentDescription = "Reconnect",
                    enabled = isCurrentScope,
                    onClick = { store.connect(containerId, containerName, appModel) }
                )
            }
        )

        // Session bar (Shell, User, Status)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp)
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val statusColor = when (store.status) {
                ContainerShellStatus.CONNECTED -> DockColors.Green
                ContainerShellStatus.ERROR -> DockColors.Red
                ContainerShellStatus.CONNECTING, ContainerShellStatus.DETECTING -> DockColors.Blue
                else -> DockColors.TextSecondary
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(7.dp))
                    .background(statusColor.copy(alpha = 0.16f))
                    .padding(horizontal = 9.dp, vertical = 5.dp)
            ) {
                DockText(store.status.label, style = DockTypography.Caption, color = statusColor)
            }

            DockClickableSurface(
                onClick = { showShellMenu = true },
                shape = RoundedCornerShape(7.dp),
                backgroundColor = DockColors.InnerSurface,
                borderColor = DockColors.Hairline
            ) {
                DockText(
                    "Shell: ${store.selectedShell}",
                    style = DockTypography.MonoSmall,
                    color = DockColors.TextPrimary,
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                )
            }

            DockClickableSurface(
                onClick = { showUserMenu = true },
                shape = RoundedCornerShape(7.dp),
                backgroundColor = DockColors.InnerSurface,
                borderColor = DockColors.Hairline
            ) {
                DockText(
                    "User: ${store.selectedUser.ifEmpty { "default" }}",
                    style = DockTypography.MonoSmall,
                    color = DockColors.TextPrimary,
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                )
            }
        }

        // Terminal Console
        val consoleShape = RoundedCornerShape(10.dp)
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp)
                .clip(consoleShape)
                .background(Color(0xFF07090D))
                .border(1.dp, DockColors.Hairline, consoleShape)
                .verticalScroll(terminalScroll)
                .padding(12.dp)
        ) {
            SelectionContainer {
                DockText(
                    text = store.terminalText.ifEmpty { "Ready…" },
                    style = DockTypography.Mono.copy(color = Color(0xFFE5E5EA))
                )
            }
        }

        // Quick special keys row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp)
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf(
                "Ctrl+C" to "\u0003",
                "Ctrl+D" to "\u0004",
                "Ctrl+L" to "\u000C",
                "Tab" to "\t",
                "Esc" to "\u001B",
                "↑" to "\u001B[A",
                "↓" to "\u001B[B"
            ).forEach { (label, seq) ->
                DockClickableSurface(
                    onClick = { store.sendInput(seq) },
                    enabled = store.isConnected,
                    shape = RoundedCornerShape(10.dp),
                    backgroundColor = DockColors.InnerSurface,
                    borderColor = DockColors.Hairline
                ) {
                    DockText(
                        label,
                        style = DockTypography.MonoSmall,
                        color = DockColors.TextPrimary,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                    )
                }
            }
        }

        // Command input bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            DockTextField(
                value = commandLine,
                onValueChange = { commandLine = it },
                placeholder = "Type command…",
                textStyle = DockTypography.Mono,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(
                    onSend = {
                        store.sendInput(commandLine + "\n")
                        commandLine = ""
                    }
                ),
                modifier = Modifier.weight(1f)
            )
            DockCircleIconButton(
                icon = Icons.AutoMirrored.Rounded.Send,
                contentDescription = "Send command",
                tint = Color.White,
                enabled = store.isConnected,
                onClick = {
                    store.sendInput(commandLine + "\n")
                    commandLine = ""
                }
            )
        }
    }

    if (showShellMenu) {
        val shells = store.shellDetection?.shells?.ifEmpty { listOf("/bin/sh", "/bin/bash") }
            ?: listOf("/bin/sh", "/bin/bash")
        DockActionMenuSheet(title = "Select Shell", onDismiss = { showShellMenu = false }) {
            shells.forEach { sh ->
                DockMenuItem(
                    title = sh,
                    selected = store.selectedShell == sh,
                    onClick = {
                        store.selectedShell = sh
                        showShellMenu = false
                        store.connect(containerId, containerName, appModel)
                    }
                )
            }
        }
    }

    if (showUserMenu) {
        DockActionMenuSheet(title = "Select User", onDismiss = { showUserMenu = false }) {
            val presets = listOf("root" to "root", "nobody" to "nobody", "" to "Container default")
            presets.forEach { (value, label) ->
                DockMenuItem(
                    title = label,
                    selected = store.selectedUser == value,
                    onClick = {
                        store.selectedUser = value
                        showUserMenu = false
                        store.connect(containerId, containerName, appModel)
                    }
                )
            }
            store.customUsers.forEach { user ->
                DockMenuItem(
                    title = user,
                    selected = store.selectedUser == user,
                    onClick = {
                        store.selectedUser = user
                        showUserMenu = false
                        store.connect(containerId, containerName, appModel)
                    }
                )
            }
            DockHairlineDivider()
            Row(
                modifier = Modifier.fillMaxWidth().padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DockTextField(
                    value = store.customUserInput,
                    onValueChange = { store.customUserInput = it },
                    placeholder = "Custom user (e.g. 1000)",
                    modifier = Modifier.weight(1f)
                )
                DockPillButton(
                    text = "Use",
                    onClick = {
                        store.commitCustomUser(appModel)
                        showUserMenu = false
                        store.connect(containerId, containerName, appModel)
                    },
                    backgroundColor = DockColors.Blue,
                    contentColor = Color.White,
                    borderColor = Color.Transparent
                )
            }
        }
    }
}
