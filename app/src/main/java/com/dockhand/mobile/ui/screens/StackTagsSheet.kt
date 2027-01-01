package com.dockhand.mobile.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.dockhand.mobile.data.models.DockhandConnectionScope
import com.dockhand.mobile.data.models.StackSummary
import com.dockhand.mobile.data.models.StackTag
import com.dockhand.mobile.data.models.StackTags
import com.dockhand.mobile.data.network.dockhandUserFacingMessage
import com.dockhand.mobile.state.AppLockManager
import com.dockhand.mobile.state.AppModel
import com.dockhand.mobile.state.StacksStore
import com.dockhand.mobile.ui.components.*
import com.dockhand.mobile.ui.theme.DockColors
import com.dockhand.mobile.ui.theme.DockTypography
import kotlinx.coroutines.launch

@Composable
fun StackTagsSheet(
    appModel: AppModel,
    store: StacksStore,
    appLock: AppLockManager,
    scopeSnapshot: DockhandConnectionScope,
    stack: StackSummary?,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val activity = LocalContext.current as? FragmentActivity
    var tags by remember { mutableStateOf(StackTags()) }
    var busy by remember { mutableStateOf(false) }
    var loaded by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var editingTag by remember { mutableStateOf<StackTag?>(null) }
    var deletingTag by remember { mutableStateOf<StackTag?>(null) }

    fun runOp(op: (suspend () -> Unit)? = null) {
        val baseUrl = appModel.normalizedBaseUrl ?: return
        val envId = scopeSnapshot.environmentId ?: return
        if (busy) return
        busy = true
        error = null
        scope.launch {
            try {
                op?.invoke()
                tags = appModel.service(baseUrl).fetchStackTags(envId)
                loaded = true
                if (op != null) store.load(appModel)
            } catch (e: Throwable) {
                error = e.dockhandUserFacingMessage
            } finally {
                busy = false
            }
        }
    }

    LaunchedEffect(Unit) { runOp() }

    DockSheetDialog(
        title = stack?.name ?: "Tags",
        onDismiss = { if (!busy) onDismiss() },
        trailingText = if (loaded) "New Tag" else null,
        trailingEnabled = !busy,
        onTrailing = { editingTag = StackTag(0, "", "blue") }
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            error?.let { DockStatusBanner(it, DockColors.Red, DockColors.RedTintBg, Icons.Rounded.Warning) }

            val composeLabels = stack?.labelTags.orEmpty()
            if (composeLabels.isNotEmpty()) {
                DockGroupedSection(
                    title = "Compose labels",
                    footer = "Edit dockhand.tags in Compose to change these labels."
                ) {
                    composeLabels.forEachIndexed { idx, label ->
                        if (idx > 0) DockHairlineDivider(startIndent = 16.dp)
                        DockText(label.name, modifier = Modifier.padding(16.dp))
                    }
                }
            }

            DockGroupedSection(
                title = "Server tags",
                footer = "Editing or deleting a tag affects all stacks and containers on this server."
            ) {
                if (busy && !loaded) {
                    Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { DockSpinner() }
                } else if (tags.catalog.isEmpty()) {
                    DockText("No tags yet. Tap New Tag to create one.", color = DockColors.TextSecondary, modifier = Modifier.padding(20.dp))
                } else {
                    tags.catalog.forEachIndexed { idx, tag ->
                        if (idx > 0) DockHairlineDivider(startIndent = 16.dp)
                        val assigned = stack != null && (tags.assignments[stack.name]?.contains(tag.id) == true)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            DockClickableSurface(
                                onClick = {
                                    if (stack != null) {
                                        val baseUrl = appModel.normalizedBaseUrl ?: return@DockClickableSurface
                                        val envId = scopeSnapshot.environmentId ?: return@DockClickableSurface
                                        runOp {
                                            appModel.service(baseUrl).setStackTag(tag.id, !assigned, stack.name, envId)
                                        }
                                    }
                                },
                                enabled = stack != null && !busy,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    modifier = Modifier.padding(vertical = 4.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(12.dp)
                                            .clip(CircleShape)
                                            .background(Color(StackTag.colorHex(tag.color)))
                                    )
                                    DockText(tag.name, style = DockTypography.Body, modifier = Modifier.weight(1f))
                                    if (stack != null) {
                                        DockIcon(
                                            imageVector = if (assigned) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                                            tint = if (assigned) DockColors.Blue else DockColors.TextSecondary,
                                            size = 20.dp
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.width(8.dp))
                            DockCircleIconButton(
                                icon = Icons.Rounded.Edit,
                                contentDescription = "Edit ${tag.name}",
                                size = 34.dp,
                                enabled = !busy,
                                onClick = { editingTag = tag }
                            )
                            Spacer(Modifier.width(6.dp))
                            DockCircleIconButton(
                                icon = Icons.Rounded.DeleteOutline,
                                contentDescription = "Delete ${tag.name}",
                                tint = DockColors.Red,
                                size = 34.dp,
                                enabled = !busy,
                                onClick = { deletingTag = tag }
                            )
                        }
                    }
                }
            }
        }
    }

    editingTag?.let { draft ->
        TagEditorSheet(
            initialTag = draft,
            catalog = tags.catalog,
            onSave = { updated ->
                editingTag = null
                val baseUrl = appModel.normalizedBaseUrl ?: return@TagEditorSheet
                runOp { appModel.service(baseUrl).saveTag(updated, delete = false) }
            },
            onDismiss = { editingTag = null }
        )
    }

    deletingTag?.let { target ->
        DockConfirmDialog(
            title = "Delete server tag?",
            message = "Delete “${target.name}” from the entire server?",
            confirmTitle = "Delete",
            isDestructive = true,
            onConfirm = {
                deletingTag = null
                val baseUrl = appModel.normalizedBaseUrl ?: return@DockConfirmDialog
                scope.launch {
                    if (appLock.authorizeSensitiveAction(activity)) {
                        runOp { appModel.service(baseUrl).saveTag(target, delete = true) }
                    }
                }
            },
            onDismiss = { deletingTag = null }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TagEditorSheet(
    initialTag: StackTag,
    catalog: List<StackTag>,
    onSave: (StackTag) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf(initialTag.name) }
    var colorKey by remember { mutableStateOf(initialTag.color) }

    val validName = remember(name, catalog) {
        val norm = StackTag.normalized(name) ?: return@remember null
        if (catalog.any { it.id != initialTag.id && it.name.equals(norm, ignoreCase = true) }) null else norm
    }

    DockSheetDialog(
        title = if (initialTag.id == 0) "New tag" else "Edit tag",
        onDismiss = onDismiss,
        leadingText = "Cancel",
        onLeading = onDismiss,
        trailingText = "Save",
        trailingEnabled = validName != null,
        onTrailing = {
            validName?.let { onSave(initialTag.copy(name = it, color = colorKey)) }
        }
    ) {
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            DockTextField(value = name, onValueChange = { name = it }, label = "Name", placeholder = "production")
            DockText(
                "Use a unique name with up to 32 letters (A–Z), digits, spaces or _ . / -",
                style = DockTypography.Caption
            )

            DockCard {
                DockText("Color", style = DockTypography.Headline)
                Spacer(Modifier.height(12.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    StackTag.palette.keys.sorted().forEach { key ->
                        val selected = key == colorKey
                        DockClickableSurface(
                            onClick = { colorKey = key },
                            shape = CircleShape,
                            backgroundColor = Color(StackTag.colorHex(key)),
                            borderColor = if (selected) Color.White else Color.Transparent,
                            modifier = Modifier.size(38.dp)
                        ) {
                            if (selected) {
                                DockIcon(
                                    Icons.Rounded.Check,
                                    tint = Color.White,
                                    size = 18.dp,
                                    modifier = Modifier.align(Alignment.Center)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
