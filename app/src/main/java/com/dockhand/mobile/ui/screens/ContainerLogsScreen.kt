package com.dockhand.mobile.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.unit.dp
import com.dockhand.mobile.data.models.DockhandConnectionScope
import com.dockhand.mobile.state.AppModel
import com.dockhand.mobile.state.ContainerLogsStore
import com.dockhand.mobile.ui.components.*
import com.dockhand.mobile.ui.theme.DockColors
import com.dockhand.mobile.ui.theme.DockTypography

@Composable
fun ContainerLogsScreen(
    containerId: String,
    containerName: String,
    scopeSnapshot: DockhandConnectionScope,
    appModel: AppModel,
    onBack: () -> Unit
) {
    val store = remember { ContainerLogsStore() }
    var reconnectRevision by remember { mutableIntStateOf(0) }
    val isCurrentScope = appModel.isCurrentScope(scopeSnapshot)

    DisposableEffect(Unit) {
        onDispose { store.cancelCurrentRun() }
    }

    LaunchedEffect(containerId, appModel.connectionScopeId, store.tail, store.follow, reconnectRevision) {
        if (isCurrentScope) {
            store.run(containerId, appModel)
        }
    }

    val highlightedLogs = remember(store.formattedLogs) {
        val tsRegex = Regex("""(?m)^(?:\[?\d{4}-\d{2}-\d{2}[ T]\d{2}:\d{2}:\d{2}(?:[.,]\d+)?(?:Z| ?[+-]\d{2}:?\d{2})?]?|[A-Z][a-z]{2}\s+\d{1,2}\s+\d{2}:\d{2}:\d{2})""")
        buildAnnotatedString {
            append(store.formattedLogs)
            tsRegex.findAll(store.formattedLogs).forEach { match ->
                addStyle(SpanStyle(color = DockColors.Blue), match.range.first, match.range.last + 1)
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DockColors.Background)
    ) {
        DockDetailTopBar(title = containerName, onBack = onBack)

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (!isCurrentScope) {
                DockStatusBanner(
                    "Server or environment changed. Go back and reopen logs for the active context.",
                    DockColors.Orange,
                    DockColors.OrangeTintBg,
                    Icons.Rounded.Warning
                )
            }

            DockCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    DockText("Logs", style = DockTypography.Headline, modifier = Modifier.weight(1f))
                    DockPillButton(
                        text = if (store.follow) "Reconnect" else "Refresh",
                        icon = Icons.Rounded.Refresh,
                        enabled = isCurrentScope,
                        onClick = { reconnectRevision++ },
                        modifier = Modifier.height(38.dp)
                    )
                }

                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    DockText("Follow", style = DockTypography.Body, modifier = Modifier.weight(1f))
                    DockToggle(
                        checked = store.follow,
                        onCheckedChange = { store.follow = it },
                        enabled = isCurrentScope
                    )
                }

                Spacer(Modifier.height(14.dp))
                DockSegmentedControl(
                    options = listOf(50, 200, 500),
                    selected = store.tail,
                    label = { it.toString() },
                    onSelect = { store.tail = it }
                )

                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    DockText(
                        store.streamStatus,
                        style = DockTypography.Footnote,
                        color = if (store.streamStatus == "Live") DockColors.Green else DockColors.TextSecondary
                    )
                    DockText("Latest first", style = DockTypography.Footnote)
                }

                if (store.skippedLogs) {
                    Spacer(Modifier.height(6.dp))
                    DockText(
                        "Some older log lines were skipped to keep up with the live stream.",
                        style = DockTypography.Caption
                    )
                }

                store.error?.let {
                    Spacer(Modifier.height(8.dp))
                    DockText(it, style = DockTypography.Footnote, color = DockColors.Red)
                }
            }

            DockCard {
                if (store.isLoading && store.rawLogs.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxWidth().height(220.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        DockSpinner(size = 24.dp)
                    }
                } else if (store.rawLogs.isEmpty()) {
                    DockText("No logs returned", style = DockTypography.MonoSmall)
                } else {
                    SelectionContainer {
                        BasicText(
                            text = highlightedLogs,
                            style = DockTypography.MonoSmall.copy(color = DockColors.TextSecondary)
                        )
                    }
                }
            }
        }
    }
}
