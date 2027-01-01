package com.dockhand.mobile.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.dockhand.mobile.data.models.*
import com.dockhand.mobile.data.network.dockhandUserFacingMessage
import com.dockhand.mobile.state.AppModel
import com.dockhand.mobile.state.StacksStore
import com.dockhand.mobile.ui.components.*
import com.dockhand.mobile.ui.theme.DockColors
import com.dockhand.mobile.ui.theme.DockTypography
import kotlinx.coroutines.launch

@Composable
fun GitRepositoriesSheet(
    appModel: AppModel,
    store: StacksStore,
    scopeSnapshot: DockhandConnectionScope,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var repositories by remember { mutableStateOf<List<GitRepository>>(emptyList()) }
    var search by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var selectedRepo by remember { mutableStateOf<GitRepository?>(null) }
    var showConnectRepo by remember { mutableStateOf(false) }

    fun reload() {
        val baseUrl = appModel.normalizedBaseUrl ?: return
        loading = true
        error = null
        scope.launch {
            try {
                repositories = appModel.service(baseUrl).fetchGitRepositories()
            } catch (e: Throwable) {
                error = e.dockhandUserFacingMessage
            } finally {
                loading = false
            }
        }
    }

    LaunchedEffect(Unit) { reload() }

    if (selectedRepo != null) {
        GitRepositoryDetailSheet(
            repo = selectedRepo!!,
            appModel = appModel,
            store = store,
            scopeSnapshot = scopeSnapshot,
            onBack = { selectedRepo = null }
        )
        return
    }

    DockSheetDialog(
        title = "Git repositories",
        onDismiss = onDismiss,
        trailingText = "Connect",
        trailingEnabled = !loading,
        onTrailing = { showConnectRepo = true }
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            DockSearchBar(query = search, onQueryChange = { search = it }, placeholder = "Search repositories")
            error?.let { DockStatusBanner(it, DockColors.Red, DockColors.RedTintBg, Icons.Rounded.Warning) }

            DockGroupedSection(
                footer = "Repositories are shared across this server. Stacks are shown for the selected environment."
            ) {
                val filtered = repositories.filter { search.isSearchMatch(listOf(it.name, it.host)) }
                when {
                    loading -> {
                        Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { DockSpinner() }
                    }
                    filtered.isEmpty() -> {
                        DockText("No repositories connected", color = DockColors.TextSecondary, modifier = Modifier.padding(20.dp))
                    }
                    else -> {
                        filtered.forEachIndexed { idx, repo ->
                            if (idx > 0) DockHairlineDivider(startIndent = 16.dp)
                            DockClickableSurface(
                                onClick = { selectedRepo = repo },
                                shape = RoundedCornerShape(0.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    DockIcon(Icons.Rounded.Folder, tint = DockColors.Blue, size = 20.dp)
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        DockText(repo.name, style = DockTypography.Headline)
                                        DockText("${repo.host} · ${repo.branch}", style = DockTypography.MonoSmall)
                                    }
                                    DockChevron()
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showConnectRepo) {
        ConnectGitRepositorySheet(
            appModel = appModel,
            onConnected = { repo ->
                repositories = listOf(repo) + repositories.filterNot { it.id == repo.id }
                showConnectRepo = false
            },
            onDismiss = { showConnectRepo = false }
        )
    }
}

@Composable
private fun ConnectGitRepositorySheet(
    appModel: AppModel,
    onConnected: (GitRepository) -> Unit,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var branch by remember { mutableStateOf("main") }
    var credentials by remember { mutableStateOf<List<GitCredentialChoice>>(emptyList()) }
    var selectedCredId by remember { mutableStateOf<Int?>(null) }
    var showCredPicker by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        val baseUrl = appModel.normalizedBaseUrl ?: return@LaunchedEffect
        credentials = runCatching { appModel.service(baseUrl).fetchGitCredentials() }.getOrDefault(emptyList())
    }

    val valid = name.trim().isNotEmpty() && GitRepository.validRemote(url.trim()) && GitRepository.validBranch(branch.trim())

    DockSheetDialog(
        title = "Connect repository",
        onDismiss = { if (!saving) onDismiss() },
        leadingText = "Cancel",
        onLeading = { if (!saving) onDismiss() },
        trailingText = if (saving) "Saving…" else "Save",
        trailingEnabled = valid && !saving,
        onTrailing = {
            val baseUrl = appModel.normalizedBaseUrl ?: return@DockSheetDialog
            saving = true
            error = null
            scope.launch {
                try {
                    val repo = appModel.service(baseUrl).connectGitRepository(name, url, branch, selectedCredId)
                    onConnected(repo)
                } catch (e: Throwable) {
                    error = e.dockhandUserFacingMessage
                } finally {
                    saving = false
                }
            }
        }
    ) {
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            DockTextField(value = name, onValueChange = { name = it }, label = "Name", placeholder = "homelab-stacks")
            DockTextField(value = url, onValueChange = { url = it }, label = "Repository URL", placeholder = "https://github.com/user/repo.git")
            DockTextField(value = branch, onValueChange = { branch = it }, label = "Default branch", placeholder = "main")

            DockClickableSurface(
                onClick = { showCredPicker = true },
                shape = RoundedCornerShape(16.dp),
                backgroundColor = DockColors.InnerSurface,
                borderColor = DockColors.Hairline,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    DockText("Git credentials", style = DockTypography.Body, modifier = Modifier.weight(1f))
                    DockText(
                        credentials.firstOrNull { it.id == selectedCredId }?.name ?: "None",
                        color = DockColors.TextSecondary
                    )
                    Spacer(Modifier.width(6.dp))
                    DockChevron()
                }
            }

            DockText(
                "Use HTTPS or SSH. Choose credentials saved in Dockhand instead of pasting tokens into the URL.",
                style = DockTypography.Caption
            )

            error?.let { DockStatusBanner(it, DockColors.Red, DockColors.RedTintBg, Icons.Rounded.Warning) }
        }
    }

    if (showCredPicker) {
        DockActionMenuSheet(title = "Git Credentials", onDismiss = { showCredPicker = false }) {
            DockMenuItem("None", selected = selectedCredId == null, onClick = { selectedCredId = null; showCredPicker = false })
            credentials.forEach { cred ->
                DockMenuItem(cred.name, selected = selectedCredId == cred.id, onClick = { selectedCredId = cred.id; showCredPicker = false })
            }
        }
    }
}

@Composable
private fun GitRepositoryDetailSheet(
    repo: GitRepository,
    appModel: AppModel,
    store: StacksStore,
    scopeSnapshot: DockhandConnectionScope,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var sources by remember { mutableStateOf<List<GitSource>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var editingSource by remember { mutableStateOf<Pair<Boolean, GitSource?>>(false to null) }
    var deployingSource by remember { mutableStateOf<GitSource?>(null) }

    fun loadSources() {
        val baseUrl = appModel.normalizedBaseUrl ?: return
        val envId = scopeSnapshot.environmentId ?: return
        loading = true
        error = null
        scope.launch {
            try {
                sources = appModel.service(baseUrl).fetchGitSources(envId).filter { it.repositoryId == repo.id }
            } catch (e: Throwable) {
                error = e.dockhandUserFacingMessage
            } finally {
                loading = false
            }
        }
    }

    LaunchedEffect(repo.id) { loadSources() }

    DockSheetDialog(
        title = repo.name,
        onDismiss = onBack,
        leadingText = "Back",
        onLeading = onBack,
        trailingText = "New Stack",
        trailingEnabled = !loading && error == null,
        onTrailing = { editingSource = true to null }
    ) {
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            DockCard {
                LabeledValueRow("Repository", repo.host)
                DockHairlineDivider(Modifier.padding(vertical = 8.dp))
                LabeledValueRow("Default branch", repo.branch)
                DockHairlineDivider(Modifier.padding(vertical = 8.dp))
                LabeledValueRow("Environment", appModel.selectedEnvironmentName)
            }

            error?.let { DockStatusBanner(it, DockColors.Red, DockColors.RedTintBg, Icons.Rounded.Warning) }

            if (loading) {
                Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { DockSpinner() }
            } else {
                sources.forEach { src ->
                    DockCard {
                        DockText(src.stackName, style = DockTypography.Headline)
                        Spacer(Modifier.height(4.dp))
                        DockText("Branch: ${src.branch ?: repo.branch}", style = DockTypography.Footnote)
                        DockText(src.composePath ?: "compose.yaml", style = DockTypography.MonoSmall)
                        Spacer(Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            DockPillButton(
                                text = "Git settings",
                                icon = Icons.Rounded.Tune,
                                onClick = { editingSource = true to src },
                                modifier = Modifier.weight(1f).height(42.dp)
                            )
                            DockPillButton(
                                text = "Deploy",
                                icon = Icons.AutoMirrored.Rounded.Send,
                                onClick = { deployingSource = src },
                                backgroundColor = DockColors.Blue,
                                contentColor = Color.White,
                                borderColor = Color.Transparent,
                                modifier = Modifier.weight(1f).height(42.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    if (editingSource.first) {
        GitStackSettingsSheet(
            repo = repo,
            existing = editingSource.second,
            appModel = appModel,
            scopeSnapshot = scopeSnapshot,
            onSaved = { saved ->
                sources = listOf(saved) + sources.filterNot { it.id == saved.id }
                editingSource = false to null
                appModel.requestDashboardRefresh()
                scope.launch { store.load(appModel) }
            },
            onDismiss = { editingSource = false to null }
        )
    }

    deployingSource?.let { src ->
        StackRedeploySheet(
            stackName = src.stackName,
            isGitStack = true,
            options = StackDeployOptions(),
            onOptionsChange = {},
            store = store,
            canDeploy = appModel.isCurrentScope(scopeSnapshot) && !store.hasPendingAction,
            onDeploy = {
                scope.launch {
                    val stub = StackSummary(name = src.stackName, status = "created", sourceType = "git")
                    store.redeploy(stub, appModel, StackDeployOptions(), expectedSource = src)
                }
            },
            onDismiss = { deployingSource = null }
        )
    }
}

@Composable
private fun GitStackSettingsSheet(
    repo: GitRepository,
    existing: GitSource?,
    appModel: AppModel,
    scopeSnapshot: DockhandConnectionScope,
    onSaved: (GitSource) -> Unit,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(existing?.stackName.orEmpty()) }
    var settings by remember { mutableStateOf(GitSourceSettings.from(existing)) }
    var branches by remember { mutableStateOf<List<String>>(emptyList()) }
    var fetchingBranches by remember { mutableStateOf(false) }
    var showBranchMenu by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val valid = settings.isValid(existing) &&
        (existing != null || name.matches(Regex("^[a-z0-9][a-z0-9_-]*$")))

    DockSheetDialog(
        title = if (existing == null) "New Git stack" else "Git settings",
        onDismiss = { if (!saving) onDismiss() },
        leadingText = "Cancel",
        onLeading = { if (!saving) onDismiss() },
        trailingText = if (saving) "Save…" else "Save",
        trailingEnabled = valid && !saving && !fetchingBranches,
        onTrailing = {
            val baseUrl = appModel.normalizedBaseUrl ?: return@DockSheetDialog
            val envId = scopeSnapshot.environmentId ?: return@DockSheetDialog
            saving = true
            error = null
            scope.launch {
                try {
                    val saved = appModel.service(baseUrl).saveGitSource(settings, name, repo.id, envId, existing)
                    onSaved(saved)
                } catch (e: Throwable) {
                    error = e.dockhandUserFacingMessage
                } finally {
                    saving = false
                }
            }
        }
    ) {
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (existing == null) {
                DockTextField(value = name, onValueChange = { name = it.lowercase() }, label = "Stack name", placeholder = "my-git-stack")
            } else {
                DockCard { LabeledValueRow("Stack name", existing.stackName) }
            }

            DockTextField(value = settings.branch, onValueChange = { settings = settings.copy(branch = it) }, label = "Branch (blank for ${repo.branch})", placeholder = repo.branch)

            DockPillButton(
                text = if (branches.isEmpty()) "Load branches" else "Choose branch (${branches.size})",
                icon = Icons.Rounded.AccountTree,
                isLoading = fetchingBranches,
                onClick = {
                    if (branches.isNotEmpty()) {
                        showBranchMenu = true
                    } else {
                        val baseUrl = appModel.normalizedBaseUrl ?: return@DockPillButton
                        fetchingBranches = true
                        scope.launch {
                            try {
                                branches = appModel.service(baseUrl).fetchGitBranches(repo.id)
                                if (branches.isNotEmpty()) showBranchMenu = true
                            } catch (e: Throwable) {
                                error = e.dockhandUserFacingMessage
                            } finally {
                                fetchingBranches = false
                            }
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )

            DockTextField(value = settings.composePath, onValueChange = { settings = settings.copy(composePath = it) }, label = "Compose path", placeholder = "compose.yaml")
            DockTextField(value = settings.envFilePath, onValueChange = { settings = settings.copy(envFilePath = it) }, label = "Optional env file path", placeholder = ".env")

            DockCard {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    DockText("Pull images", modifier = Modifier.weight(1f))
                    DockToggle(settings.repullImages, { settings = settings.copy(repullImages = it) })
                }
                DockHairlineDivider(Modifier.padding(vertical = 10.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    DockText("Build images", modifier = Modifier.weight(1f))
                    DockToggle(settings.buildOnDeploy, { settings = settings.copy(buildOnDeploy = it) })
                }
                DockHairlineDivider(Modifier.padding(vertical = 10.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    DockText("Force recreate", modifier = Modifier.weight(1f))
                    DockToggle(settings.forceRedeploy, { settings = settings.copy(forceRedeploy = it) })
                }
            }

            error?.let { DockStatusBanner(it, DockColors.Red, DockColors.RedTintBg, Icons.Rounded.Warning) }
        }
    }

    if (showBranchMenu) {
        DockActionMenuSheet(title = "Choose Branch", onDismiss = { showBranchMenu = false }) {
            DockMenuItem("Default branch (${repo.branch})", selected = settings.branch.isEmpty(), onClick = {
                settings = settings.copy(branch = "")
                showBranchMenu = false
            })
            branches.forEach { b ->
                DockMenuItem(b, selected = settings.branch == b, onClick = {
                    settings = settings.copy(branch = b)
                    showBranchMenu = false
                })
            }
        }
    }
}

@Composable
fun LabeledValueRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        DockText(label, style = DockTypography.Footnote, modifier = Modifier.weight(1f))
        DockText(value, style = DockTypography.Subheadline, color = DockColors.TextPrimary)
    }
}
