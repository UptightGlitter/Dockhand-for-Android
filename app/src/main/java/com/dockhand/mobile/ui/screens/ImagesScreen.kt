package com.dockhand.mobile.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Label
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
import com.dockhand.mobile.state.*
import com.dockhand.mobile.ui.components.*
import com.dockhand.mobile.ui.theme.DockColors
import com.dockhand.mobile.ui.theme.DockTypography
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private enum class ImageStateFilter(val title: String) {
    ALL("All"),
    IN_USE("In use"),
    SOME_UNUSED("Some unused"),
    UNUSED("Unused")
}

private enum class ImagePruneMode(val title: String, val confirmTitle: String, val message: String) {
    DANGLING(
        "Prune dangling images",
        "Prune",
        "This removes untagged intermediate layers in the selected Dockhand environment."
    ),
    ALL_UNUSED(
        "Prune unused images",
        "Prune unused",
        "This removes every image not used by any container in the selected Dockhand environment."
    )
}

@Composable
fun ImagesScreen(
    appModel: AppModel,
    store: ImagesStore,
    appLock: AppLockManager,
    onSelectImage: (ImageSummary) -> Unit
) {
    val scope = rememberCoroutineScope()
    val activity = LocalContext.current as? FragmentActivity
    var stateFilter by remember { mutableStateOf(ImageStateFilter.ALL) }
    var searchText by remember { mutableStateOf("") }
    var showFilterMenu by remember { mutableStateOf(false) }
    var showPullSheet by remember { mutableStateOf(false) }
    var pruneConfirm by remember { mutableStateOf<ImagePruneMode?>(null) }

    LaunchedEffect("${appModel.connectionLoadId}:${appModel.dashboardRefreshRevision}") {
        store.load(appModel)
    }

    val repoUsage = remember(store.images) {
        store.images.groupBy { it.repositoryKey }.mapValues { (_, list) ->
            Pair(list.any { it.containers > 0 }, list.any { it.containers == 0 })
        }
    }

    val filteredImages = remember(store.images, repoUsage, stateFilter, searchText) {
        store.images.filter { img ->
            val (hasUsed, hasUnused) = repoUsage[img.repositoryKey] ?: Pair(img.containers > 0, img.containers == 0)
            val stateMatches = when (stateFilter) {
                ImageStateFilter.ALL -> true
                ImageStateFilter.IN_USE -> img.containers > 0
                ImageStateFilter.SOME_UNUSED -> hasUsed && hasUnused
                ImageStateFilter.UNUSED -> img.containers == 0
            }
            stateMatches && searchText.isSearchMatch(listOf(img.displayName, img.repositoryKey, img.shortId))
        }
    }

    val isPruning = store.activeActionId == "prune" || store.activeActionId == "prune-unused"

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DockColors.Background)
    ) {
        DockLargeTopHeader(
            title = "Images",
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
                    contentDescription = "Filter images",
                    tint = if (stateFilter != ImageStateFilter.ALL) DockColors.Blue else DockColors.TextPrimary,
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

            // Image actions
            DockCard(contentPadding = PaddingValues(12.dp)) {
                DockText("IMAGE ACTIONS", style = DockTypography.Caption2, color = DockColors.TextSecondary)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    DockPillButton(
                        text = "Prune",
                        icon = Icons.Rounded.AutoFixHigh,
                        isLoading = store.activeActionId == "prune",
                        enabled = !isPruning && appModel.selectedEnvironment != null,
                        onClick = { pruneConfirm = ImagePruneMode.DANGLING },
                        backgroundColor = DockColors.InnerSurface,
                        contentColor = DockColors.TextPrimary,
                        borderColor = DockColors.HairlineStrong,
                        modifier = Modifier.weight(1f).height(40.dp)
                    )
                    DockPillButton(
                        text = "Prune unused",
                        icon = Icons.Rounded.AutoFixHigh,
                        isLoading = store.activeActionId == "prune-unused",
                        enabled = !isPruning && appModel.selectedEnvironment != null,
                        onClick = { pruneConfirm = ImagePruneMode.ALL_UNUSED },
                        backgroundColor = DockColors.AmberButtonBg,
                        contentColor = DockColors.Orange,
                        borderColor = DockColors.Orange.copy(alpha = 0.28f),
                        modifier = Modifier.weight(1f).height(40.dp)
                    )
                }
                Spacer(Modifier.height(8.dp))
                DockPillButton(
                    text = "Pull image",
                    icon = Icons.Rounded.ArrowCircleDown,
                    enabled = appModel.selectedEnvironment != null,
                    onClick = { showPullSheet = true },
                    backgroundColor = DockColors.Blue,
                    contentColor = Color.White,
                    borderColor = Color.Transparent,
                    modifier = Modifier.fillMaxWidth().height(42.dp)
                )
            }

            DockSearchBar(
                query = searchText,
                onQueryChange = { searchText = it },
                placeholder = "Search images"
            )

            store.error?.let {
                DockStatusBanner(it, DockColors.Red, DockColors.RedTintBg, Icons.Rounded.Warning)
            }
            store.listActionMessage?.let {
                DockStatusBanner(it, DockColors.Green, DockColors.GreenTintBg, Icons.Rounded.CheckCircle)
            }

            DockGroupedSection(title = "Images") {
                when {
                    appModel.isLoadingEnvironments && appModel.selectedEnvironment == null -> {
                        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            DockSpinner(size = 18.dp)
                            DockText("Loading environments…", color = DockColors.TextSecondary)
                        }
                    }
                    store.isLoading && store.images.isEmpty() -> {
                        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            DockSpinner(size = 18.dp)
                            DockText("Loading…", color = DockColors.TextSecondary)
                        }
                    }
                    filteredImages.isEmpty() -> {
                        val msg = when {
                            searchText.trim().isNotEmpty() -> "No results for “${searchText.trim()}”"
                            stateFilter == ImageStateFilter.ALL -> "No images"
                            else -> "No images in ${stateFilter.title}"
                        }
                        DockText(msg, color = DockColors.TextSecondary, modifier = Modifier.padding(16.dp))
                    }
                    else -> {
                        filteredImages.forEachIndexed { idx, img ->
                            if (idx > 0) DockHairlineDivider(startIndent = 14.dp)
                            val usage = repoUsage[img.repositoryKey]
                            val partiallyUnused = usage != null && usage.first && usage.second
                            ImageRow(
                                image = img,
                                isPartiallyUnused = partiallyUnused,
                                onClick = { onSelectImage(img) }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showFilterMenu) {
        DockActionMenuSheet(title = "Filter Images", onDismiss = { showFilterMenu = false }) {
            ImageStateFilter.entries.forEach { f ->
                DockMenuItem(
                    title = f.title,
                    selected = stateFilter == f,
                    onClick = {
                        stateFilter = f
                        showFilterMenu = false
                    }
                )
            }
        }
    }

    pruneConfirm?.let { mode ->
        DockConfirmDialog(
            title = mode.title,
            message = mode.message,
            confirmTitle = mode.confirmTitle,
            isDestructive = true,
            onConfirm = {
                val dangling = mode == ImagePruneMode.DANGLING
                val snap = appModel.connectionScope
                pruneConfirm = null
                scope.launch {
                    if (appLock.authorizeSensitiveAction(activity) && appModel.isCurrentScope(snap)) {
                        store.pruneImages(dangling, appModel)
                    }
                }
            },
            onDismiss = { pruneConfirm = null }
        )
    }

    if (showPullSheet) {
        PullImageSheet(
            appModel = appModel,
            store = store,
            suggestedName = "",
            actionScope = ImageActionScope.ListScope,
            onDismiss = { showPullSheet = false }
        )
    }
}

@Composable
private fun ImageRow(
    image: ImageSummary,
    isPartiallyUnused: Boolean,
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
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    DockText(
                        text = image.displayName,
                        style = DockTypography.Headline.copy(fontSize = 16.sp),
                        maxLines = 1,
                        modifier = Modifier.weight(1f)
                    )
                    if (image.isUnused || isPartiallyUnused) {
                        Spacer(Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(5.dp))
                                .background(DockColors.OrangeTintBg)
                                .padding(horizontal = 7.dp, vertical = 2.dp)
                        ) {
                            DockText(
                                text = if (image.isUnused) "Unused" else "Some unused",
                                style = DockTypography.Caption2,
                                color = DockColors.Orange
                            )
                        }
                    }
                }
                DockText(image.shortId, style = DockTypography.MonoSmall)
                DockText(
                    "${image.size.formatBytes()}  ${image.createdAtText}  ${image.containers.containersText()}",
                    style = DockTypography.Footnote,
                    maxLines = 1
                )
            }
            Spacer(Modifier.width(8.dp))
            DockChevron()
        }
    }
}

@Composable
fun ImageDetailScreen(
    initialImage: ImageSummary,
    scopeSnapshot: DockhandConnectionScope,
    appModel: AppModel,
    store: ImagesStore,
    appLock: AppLockManager,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val activity = LocalContext.current as? FragmentActivity
    val isCurrentScope = appModel.isCurrentScope(scopeSnapshot)
    val liveImage = if (isCurrentScope) store.image(initialImage.id) ?: initialImage else initialImage

    var scanResult by remember { mutableStateOf<ImageScanDocument?>(null) }
    var showPullSheet by remember { mutableStateOf(false) }
    var showTagSheet by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var deleteTagTarget by remember { mutableStateOf<String?>(null) }

    Column(modifier = Modifier.fillMaxSize().background(DockColors.Background)) {
        DockDetailTopBar(title = liveImage.displayName, onBack = onBack)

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
                    "Server or environment changed. Go back and reopen this image before running actions.",
                    DockColors.Orange,
                    DockColors.OrangeTintBg,
                    Icons.Rounded.Warning
                )
            }

            store.error?.let {
                DockStatusBanner(it, DockColors.Red, DockColors.RedTintBg, Icons.Rounded.Warning)
            } ?: store.actionMessageFor(liveImage.id)?.let {
                DockStatusBanner(it, DockColors.Green, DockColors.GreenTintBg, Icons.Rounded.CheckCircle)
            }

            // Summary Card
            DockCard {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DockText(liveImage.displayName, style = DockTypography.Title3, modifier = Modifier.weight(1f))
                    if (liveImage.isUnused) {
                        DockText("Unused", style = DockTypography.Caption, color = DockColors.Orange)
                    }
                }
                Spacer(Modifier.height(6.dp))
                SelectionContainer {
                    DockText(liveImage.id, style = DockTypography.MonoSmall)
                }
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                    ImageMetric("Size", liveImage.size.formatBytes(), Modifier.weight(1f))
                    ImageMetric("Virtual", liveImage.virtualSize.formatBytes(), Modifier.weight(1f))
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                    ImageMetric("Created", liveImage.createdAtText, Modifier.weight(1f))
                    ImageMetric("Used by", liveImage.containers.containersText(), Modifier.weight(1f))
                }
            }

            // Actions 2x2 Grid
            DockCard {
                DockText("ACTIONS", style = DockTypography.Caption2, color = DockColors.TextSecondary)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    DockActionGridTile(
                        title = "Scan",
                        icon = Icons.Rounded.Security,
                        isLoading = store.isRunning("scan", liveImage.id),
                        enabled = isCurrentScope,
                        onClick = {
                            scope.launch {
                                try {
                                    scanResult = store.scanImage(liveImage, appModel)
                                } catch (e: Throwable) {
                                    store.error = e.dockhandUserFacingMessage
                                }
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )
                    DockActionGridTile(
                        title = "Tag",
                        icon = Icons.AutoMirrored.Rounded.Label,
                        enabled = isCurrentScope,
                        onClick = { showTagSheet = true },
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    DockActionGridTile(
                        title = "Pull",
                        icon = Icons.Rounded.ArrowCircleDown,
                        prominent = true,
                        enabled = isCurrentScope,
                        onClick = { showPullSheet = true },
                        modifier = Modifier.weight(1f)
                    )
                    DockActionGridTile(
                        title = "Delete",
                        icon = Icons.Rounded.DeleteOutline,
                        destructive = true,
                        enabled = isCurrentScope && liveImage.containers == 0,
                        isLoading = store.isRunning("delete", liveImage.id),
                        onClick = { showDeleteConfirm = true },
                        modifier = Modifier.weight(1f)
                    )
                }
                if (liveImage.containers > 0) {
                    Spacer(Modifier.height(10.dp))
                    DockText(
                        "Delete is disabled while the image is used by containers.",
                        style = DockTypography.Footnote
                    )
                }
            }

            // Tags Card
            DockCard {
                DockText("Tags", style = DockTypography.Headline)
                Spacer(Modifier.height(10.dp))
                if (liveImage.allTags.isEmpty()) {
                    DockText("No tags", color = DockColors.TextSecondary)
                } else {
                    liveImage.allTags.forEachIndexed { idx, tag ->
                        if (idx > 0) DockHairlineDivider(Modifier.padding(vertical = 8.dp))
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            SelectionContainer(modifier = Modifier.weight(1f)) {
                                DockText(tag, style = DockTypography.MonoSmall, color = DockColors.TextPrimary)
                            }
                            Spacer(Modifier.width(8.dp))
                            DockCircleIconButton(
                                icon = Icons.Rounded.DeleteOutline,
                                contentDescription = "Remove tag $tag",
                                tint = DockColors.Red,
                                size = 34.dp,
                                enabled = isCurrentScope && !store.isRunning("delete-tag", tag),
                                onClick = { deleteTagTarget = tag }
                            )
                        }
                    }
                }
            }

            if (liveImage.allDigests.isNotEmpty()) {
                DockCard {
                    DockText("Digests", style = DockTypography.Headline)
                    Spacer(Modifier.height(8.dp))
                    SelectionContainer {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            liveImage.allDigests.forEach { d ->
                                DockText(d, style = DockTypography.MonoSmall)
                            }
                        }
                    }
                }
            }

            if (liveImage.labelPairs.isNotEmpty()) {
                DockCard {
                    DockText("Labels", style = DockTypography.Headline)
                    Spacer(Modifier.height(10.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        liveImage.labelPairs.forEach { (k, v) ->
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                DockText(k, style = DockTypography.MonoSmall, color = DockColors.Blue)
                                SelectionContainer {
                                    DockText(v, style = DockTypography.Footnote)
                                }
                            }
                        }
                    }
                }
            }

            scanResult?.let { scan ->
                DockCard {
                    DockText("Scan", style = DockTypography.Headline)
                    Spacer(Modifier.height(6.dp))
                    DockText(scan.message, style = DockTypography.Footnote)
                    if (scan.results.isEmpty()) {
                        Spacer(Modifier.height(4.dp))
                        DockText("No vulnerabilities reported", style = DockTypography.Footnote, color = DockColors.Green)
                    } else {
                        Spacer(Modifier.height(8.dp))
                        scan.results.forEach { line ->
                            DockText(line, style = DockTypography.MonoSmall)
                        }
                    }
                }
            }
        }
    }

    if (showPullSheet) {
        PullImageSheet(
            appModel = appModel,
            store = store,
            suggestedName = liveImage.displayName,
            actionScope = ImageActionScope.ImageScope(liveImage.id),
            onDismiss = { showPullSheet = false }
        )
    }

    if (showTagSheet) {
        TagImageSheet(
            image = liveImage,
            appModel = appModel,
            store = store,
            onDismiss = { showTagSheet = false }
        )
    }

    if (showDeleteConfirm) {
        DockConfirmDialog(
            title = "Delete image",
            message = "This removes the full image object from the selected Dockhand environment.",
            confirmTitle = "Delete image",
            isDestructive = true,
            onConfirm = {
                showDeleteConfirm = false
                scope.launch {
                    if (appLock.authorizeSensitiveAction(activity) && appModel.isCurrentScope(scopeSnapshot)) {
                        if (store.deleteImage(liveImage.id, appModel)) onBack()
                    }
                }
            },
            onDismiss = { showDeleteConfirm = false }
        )
    }

    deleteTagTarget?.let { tagRef ->
        DockConfirmDialog(
            title = "Delete tag",
            message = "Remove tag $tagRef?",
            confirmTitle = "Delete tag",
            isDestructive = true,
            onConfirm = {
                deleteTagTarget = null
                scope.launch {
                    if (appLock.authorizeSensitiveAction(activity) && appModel.isCurrentScope(scopeSnapshot)) {
                        store.deleteImageTag(tagRef, liveImage.id, appModel)
                    }
                }
            },
            onDismiss = { deleteTagTarget = null }
        )
    }
}

@Composable
private fun ImageMetric(title: String, value: String, modifier: Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        DockText(title, style = DockTypography.Caption)
        DockText(value, style = DockTypography.Subheadline.copy(fontWeight = FontWeight.Medium))
    }
}

@Composable
private fun PullImageSheet(
    appModel: AppModel,
    store: ImagesStore,
    suggestedName: String,
    actionScope: ImageActionScope,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var imageName by remember { mutableStateOf(suggestedName) }
    var pullJob by remember { mutableStateOf<Job?>(null) }

    DisposableEffect(Unit) {
        store.resetPullProgress()
        onDispose { pullJob?.cancel() }
    }

    DockSheetDialog(
        title = "Pull image",
        onDismiss = {
            pullJob?.cancel()
            onDismiss()
        },
        leadingText = if (store.pullStatus == ImagePullStatus.PULLING) "Cancel" else null,
        onLeading = if (store.pullStatus == ImagePullStatus.PULLING) {
            { pullJob?.cancel() }
        } else null
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (store.pullStatus == ImagePullStatus.IDLE) {
                DockTextField(
                    value = imageName,
                    onValueChange = { imageName = it },
                    label = "Image reference",
                    placeholder = "nginx:latest or ghcr.io/org/app:tag"
                )
                DockPillButton(
                    text = "Pull image",
                    icon = Icons.Rounded.ArrowCircleDown,
                    enabled = imageName.trim().isNotEmpty(),
                    onClick = {
                        pullJob = scope.launch {
                            store.pullImage(imageName.trim(), actionScope, appModel)
                        }
                    },
                    backgroundColor = DockColors.Blue,
                    contentColor = Color.White,
                    borderColor = Color.Transparent,
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                DockCard {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (store.pullStatus == ImagePullStatus.PULLING) {
                            DockSpinner(size = 18.dp, color = DockColors.Blue)
                        }
                        DockText(
                            text = when (store.pullStatus) {
                                ImagePullStatus.PULLING -> store.pullStatusMessage ?: "Pulling image…"
                                ImagePullStatus.COMPLETE -> if (store.isPulledImageUpToDate) "Image is already up to date" else "Pull completed"
                                ImagePullStatus.FAILED -> store.pullError ?: "Image pull failed"
                                ImagePullStatus.CANCELLED -> "Cancelled"
                                ImagePullStatus.IDLE -> ""
                            },
                            style = DockTypography.Headline,
                            color = when (store.pullStatus) {
                                ImagePullStatus.COMPLETE -> DockColors.Green
                                ImagePullStatus.FAILED -> DockColors.Red
                                else -> DockColors.TextPrimary
                            }
                        )
                    }
                    if (store.pullLayers.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        DockProgressBar(progress = store.pullProgress, tint = DockColors.Blue)
                        Spacer(Modifier.height(6.dp))
                        val bytesLabel = if (store.pullTotalBytes > 0) {
                            " · ${store.pullDownloadedBytes.formatBytes()} / ${store.pullTotalBytes.formatBytes()}"
                        } else ""
                        DockText(
                            "${store.pullLayers.count { it.isComplete }} / ${store.pullLayers.size} layers$bytesLabel",
                            style = DockTypography.Caption
                        )
                    }
                }

                if (store.pullLayers.isNotEmpty()) {
                    DockCard {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            store.pullLayers.forEach { layer ->
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(Modifier.fillMaxWidth()) {
                                        DockText(layer.id, style = DockTypography.MonoSmall, color = DockColors.TextPrimary)
                                        Spacer(Modifier.width(8.dp))
                                        DockText(
                                            layer.status,
                                            style = DockTypography.Caption,
                                            color = if (layer.isComplete) DockColors.Green else DockColors.TextSecondary,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    layer.percentage?.let { pct ->
                                        DockProgressBar(progress = pct, tint = DockColors.Blue, height = 3.dp)
                                    }
                                }
                            }
                        }
                    }
                }

                if (store.pullOutput.isNotEmpty()) {
                    DockCard(backgroundColor = Color(0xFF0A0A0C)) {
                        DockText(store.pullOutput.takeLast(40).joinToString("\n"), style = DockTypography.MonoSmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun TagImageSheet(
    image: ImageSummary,
    appModel: AppModel,
    store: ImagesStore,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var repo by remember { mutableStateOf(image.repositoryKey) }
    var tag by remember { mutableStateOf("latest") }
    var saving by remember { mutableStateOf(false) }

    DockSheetDialog(
        title = "Tag image",
        onDismiss = { if (!saving) onDismiss() },
        leadingText = "Cancel",
        onLeading = { if (!saving) onDismiss() },
        trailingText = if (saving) "Saving…" else "Save",
        trailingEnabled = repo.trim().isNotEmpty() && tag.trim().isNotEmpty() && !saving,
        onTrailing = {
            saving = true
            scope.launch {
                store.tagImage(image, repo.trim(), tag.trim(), appModel)
                saving = false
                onDismiss()
            }
        }
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            DockTextField(value = repo, onValueChange = { repo = it }, label = "Repository", placeholder = "myrepo/app")
            DockTextField(value = tag, onValueChange = { tag = it }, label = "Tag", placeholder = "v1.0")
        }
    }
}
