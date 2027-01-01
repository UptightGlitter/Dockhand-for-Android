package com.dockhand.mobile.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Label
import androidx.compose.material.icons.rounded.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dockhand.mobile.data.models.*
import com.dockhand.mobile.state.AppLockManager
import com.dockhand.mobile.state.AppModel
import com.dockhand.mobile.state.StacksStore
import com.dockhand.mobile.ui.components.*
import com.dockhand.mobile.ui.theme.DockColors
import com.dockhand.mobile.ui.theme.DockTypography
import kotlinx.coroutines.launch

private enum class StackListSort(val title: String) {
    NAME("Name"),
    STATE("State"),
    TAGS("Tags")
}

@Composable
fun StacksScreen(
    appModel: AppModel,
    store: StacksStore,
    appLock: AppLockManager,
    onSelectStack: (StackSummary) -> Unit
) {
    val scope = rememberCoroutineScope()
    var sort by remember { mutableStateOf(StackListSort.NAME) }
    var stateFilter by remember { mutableStateOf<DockhandStateFilter>(DockhandStateFilter.All) }
    var tagFilter by remember { mutableStateOf<String?>(null) }
    var searchText by remember { mutableStateOf("") }
    var showFilterMenu by remember { mutableStateOf(false) }
    var showCreateStack by remember { mutableStateOf(false) }
    var showGitBrowser by remember { mutableStateOf(false) }
    var showTagManager by remember { mutableStateOf(false) }

    LaunchedEffect("${appModel.connectionLoadId}:${appModel.dashboardRefreshRevision}") {
        store.load(appModel)
    }

    LaunchedEffect(appModel.connectionScopeId) {
        tagFilter = null
    }

    val availableTags = remember(store.stacks, store.tags) {
        store.stacks.flatMap { store.tags.visible(it).map { t -> t.name } }
            .distinct()
            .sortedBy { it.lowercase() }
    }

    val availableStates = remember(store.stacks) {
        store.stacks.map { it.status.normalizedDockhandState }
            .distinct()
            .sortedWith(compareBy<String> { it.dockhandStateRank }.thenBy { it })
    }

    val filteredStacks = remember(store.stacks, store.tags, stateFilter, tagFilter, searchText, sort) {
        val list = store.stacks.filter { st ->
            val tagNames = store.tags.visible(st).map { it.name }
            stateFilter.matches(st.status) &&
                searchText.isSearchMatch(listOf(st.name) + tagNames) &&
                (tagFilter == null || tagFilter in tagNames)
        }
        when (sort) {
            StackListSort.NAME -> list.sortedBy { it.name.lowercase() }
            StackListSort.STATE -> list.sortedWith(
                compareBy<StackSummary> { it.status.dockhandStateRank }.thenBy { it.name.lowercase() }
            )
            StackListSort.TAGS -> list.sortedWith { a, b ->
                val la = store.tags.visible(a).joinToString(", ") { it.name }
                val lb = store.tags.visible(b).joinToString(", ") { it.name }
                when {
                    la.isEmpty() != lb.isEmpty() -> if (la.isEmpty()) 1 else -1
                    else -> {
                        val cmp = la.compareTo(lb, ignoreCase = true)
                        if (cmp != 0) cmp else a.name.compareTo(b.name, ignoreCase = true)
                    }
                }
            }
        }
    }

    val canMutate = appModel.normalizedBaseUrl != null && appModel.selectedEnvironment != null && !store.hasPendingAction

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DockColors.Background)
    ) {
        DockLargeTopHeader(
            title = "Stacks",
            actions = {
                DockCircleIconButton(
                    icon = Icons.Rounded.AccountTree,
                    contentDescription = "Git repositories",
                    enabled = canMutate,
                    onClick = { showGitBrowser = true }
                )
                Spacer(Modifier.width(6.dp))
                DockCircleIconButton(
                    icon = Icons.Rounded.Add,
                    contentDescription = "Create stack",
                    enabled = canMutate,
                    onClick = { showCreateStack = true }
                )
                Spacer(Modifier.width(6.dp))
                DockCircleIconButton(
                    icon = Icons.Rounded.FilterList,
                    contentDescription = "Filter, sort, and tags",
                    tint = if (stateFilter != DockhandStateFilter.All || tagFilter != null) DockColors.Blue else DockColors.TextPrimary,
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
                placeholder = "Search stacks"
            )

            store.error?.let {
                DockStatusBanner(it, DockColors.Red, DockColors.RedTintBg, Icons.Rounded.Warning)
            }

            if (tagFilter != null || stateFilter != DockhandStateFilter.All) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    tagFilter?.let { tf ->
                        DockClickableSurface(
                            onClick = { tagFilter = null },
                            shape = RoundedCornerShape(7.dp),
                            backgroundColor = DockColors.BlueTintBg,
                            borderColor = DockColors.Blue.copy(alpha = 0.35f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                DockText(tf, style = DockTypography.Caption, color = DockColors.Blue)
                                DockIcon(Icons.Rounded.Close, tint = DockColors.Blue, size = 14.dp)
                            }
                        }
                    }
                    if (stateFilter != DockhandStateFilter.All) {
                        DockClickableSurface(
                            onClick = { stateFilter = DockhandStateFilter.All },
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
            }

            DockGroupedSection(title = "Stacks") {
                when {
                    appModel.isLoadingEnvironments && appModel.selectedEnvironment == null -> {
                        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            DockSpinner(size = 18.dp)
                            DockText("Loading environments…", color = DockColors.TextSecondary)
                        }
                    }
                    store.isLoading && store.stacks.isEmpty() -> {
                        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            DockSpinner(size = 18.dp)
                            DockText("Loading…", color = DockColors.TextSecondary)
                        }
                    }
                    store.error == null && filteredStacks.isEmpty() -> {
                        val emptyMsg = when {
                            searchText.trim().isNotEmpty() -> "No results for “${searchText.trim()}”"
                            stateFilter == DockhandStateFilter.All -> "No stacks"
                            else -> "No stacks in ${stateFilter.title}"
                        }
                        DockText(emptyMsg, color = DockColors.TextSecondary, modifier = Modifier.padding(16.dp))
                    }
                    else -> {
                        filteredStacks.forEachIndexed { idx, stack ->
                            if (idx > 0) DockHairlineDivider(startIndent = 52.dp)
                            StackRow(
                                stack = stack,
                                tags = store.tags.visible(stack),
                                appModel = appModel,
                                onClick = { onSelectStack(stack) }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showFilterMenu) {
        DockActionMenuSheet(
            title = "Stacks Options",
            onDismiss = { showFilterMenu = false }
        ) {
            DockMenuItem(
                title = "Refresh stacks",
                icon = Icons.Rounded.Refresh,
                onClick = {
                    showFilterMenu = false
                    scope.launch {
                        appModel.recoverConnectionIfNeeded()
                        store.load(appModel)
                    }
                }
            )
            DockMenuItem(
                title = "Manage tags",
                icon = Icons.AutoMirrored.Rounded.Label,
                onClick = {
                    showFilterMenu = false
                    showTagManager = true
                }
            )
            if (availableTags.isNotEmpty()) {
                DockHairlineDivider()
                DockText("TAGS", style = DockTypography.Caption2, color = DockColors.TextSecondary, modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp))
                DockMenuItem(
                    title = "All tags",
                    selected = tagFilter == null,
                    onClick = {
                        tagFilter = null
                        showFilterMenu = false
                    }
                )
                availableTags.forEach { name ->
                    DockMenuItem(
                        title = name,
                        selected = tagFilter == name,
                        onClick = {
                            tagFilter = name
                            showFilterMenu = false
                        }
                    )
                }
            }
            DockHairlineDivider()
            DockText("SORT", style = DockTypography.Caption2, color = DockColors.TextSecondary, modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp))
            StackListSort.entries.forEach { option ->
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
            DockText("FILTER", style = DockTypography.Caption2, color = DockColors.TextSecondary, modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp))
            DockMenuItem(
                title = "All states",
                selected = stateFilter == DockhandStateFilter.All,
                onClick = {
                    stateFilter = DockhandStateFilter.All
                    showFilterMenu = false
                }
            )
            availableStates.forEach { st ->
                val f = DockhandStateFilter.State(st)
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

    if (showCreateStack) {
        CreateStackSheet(
            appModel = appModel,
            store = store,
            scopeSnapshot = appModel.connectionScope,
            onDismiss = { showCreateStack = false },
            onCreated = { name ->
                showCreateStack = false
                searchText = ""
                stateFilter = DockhandStateFilter.All
                tagFilter = null
                store.stackNamed(name)?.let(onSelectStack)
            }
        )
    }

    if (showGitBrowser) {
        GitRepositoriesSheet(
            appModel = appModel,
            store = store,
            scopeSnapshot = appModel.connectionScope,
            onDismiss = { showGitBrowser = false }
        )
    }

    if (showTagManager) {
        StackTagsSheet(
            appModel = appModel,
            store = store,
            appLock = appLock,
            scopeSnapshot = appModel.connectionScope,
            stack = null,
            onDismiss = { showTagManager = false }
        )
    }
}

@Composable
private fun StackRow(
    stack: StackSummary,
    tags: List<StackTag>,
    appModel: AppModel,
    onClick: () -> Unit
) {
    val primaryContainer = stack.containerDetails.firstOrNull {
        it.name.equals(stack.name, ignoreCase = true) || it.service.equals(stack.name, ignoreCase = true)
    } ?: stack.containerDetails.firstOrNull()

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
                image = primaryContainer?.image.orEmpty(),
                name = stack.name,
                appModel = appModel,
                size = 30.dp
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    DockText(
                        text = stack.name,
                        style = DockTypography.Headline.copy(fontSize = 15.5.sp),
                        maxLines = 1,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    val running = stack.status.normalizedDockhandState == "running"
                    DockText(
                        text = stack.status.dockhandStateLabel.uppercase(),
                        style = DockTypography.Caption.copy(fontWeight = FontWeight.Bold),
                        color = if (running) DockColors.Green else DockColors.TextSecondary
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DockText(
                        text = stack.servicesCount.servicesText(),
                        style = DockTypography.Footnote,
                        color = DockColors.TextSecondary
                    )
                    if (stack.isGitStack) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(5.dp))
                                .background(DockColors.BlueTintBg)
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            DockText("Git", style = DockTypography.Caption2, color = DockColors.Blue)
                        }
                    }
                }
                if (tags.isNotEmpty()) {
                    StackTagBadgesRow(tags)
                }
            }
            Spacer(Modifier.width(8.dp))
            DockChevron()
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StackTagBadgesRow(tags: List<StackTag>) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        tags.forEach { tag ->
            val tint = Color(StackTag.colorHex(tag.color))
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(tint.copy(alpha = 0.16f))
                    .padding(horizontal = 7.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(tint)
                )
                DockText(
                    text = tag.name,
                    style = DockTypography.Caption.copy(fontWeight = FontWeight.SemiBold),
                    color = DockColors.TextPrimary,
                    maxLines = 1
                )
            }
        }
    }
}
