package com.dockhand.mobile.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dockhand.mobile.data.models.DockhandServerAddress
import com.dockhand.mobile.data.models.metadataChips
import com.dockhand.mobile.state.AppModel
import com.dockhand.mobile.ui.theme.DockColors
import com.dockhand.mobile.ui.theme.DockTypography
import kotlinx.coroutines.launch

@Composable
fun EnvironmentHeaderBar(
    appModel: AppModel,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    var showEnvMenu by remember { mutableStateOf(false) }
    var showServerMenu by remember { mutableStateOf(false) }

    DockCard(
        modifier = modifier,
        cornerRadius = 22.dp,
        backgroundColor = DockColors.CardSurface,
        borderColor = DockColors.Hairline,
        contentPadding = PaddingValues(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            val canPickServer = appModel.showsServerPickerInHeader && appModel.serverProfiles.size > 1
            DockClickableSurface(
                onClick = { if (canPickServer) showServerMenu = true },
                enabled = canPickServer,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(vertical = 2.dp)
                ) {
                    DockIcon(Icons.Rounded.Dns, tint = DockColors.TextSecondary, size = 18.dp)
                    Column(modifier = Modifier.weight(1f, fill = false)) {
                        DockText(
                            text = appModel.selectedProfileName,
                            style = DockTypography.Headline.copy(fontSize = 15.sp),
                            maxLines = 1
                        )
                        val host = DockhandServerAddress.hostOf(appModel.normalizedBaseUrl)
                        if (!host.isNullOrBlank()) {
                            DockText(
                                text = host,
                                style = DockTypography.MonoSmall.copy(fontSize = 12.sp),
                                color = DockColors.TextSecondary,
                                maxLines = 1
                            )
                        }
                    }
                    if (canPickServer) {
                        DockIcon(Icons.Rounded.UnfoldMore, tint = DockColors.TextSecondary, size = 16.dp)
                    }
                }
            }

            DockClickableSurface(
                onClick = { if (appModel.environments.isNotEmpty()) showEnvMenu = true },
                enabled = appModel.environments.isNotEmpty(),
                shape = CircleShape,
                backgroundColor = DockColors.Blue,
                modifier = Modifier
                    .widthIn(min = 140.dp, max = 210.dp)
                    .height(42.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    DockIcon(Icons.Rounded.Public, tint = Color.White, size = 17.dp)
                    DockText(
                        text = if (appModel.isLoadingEnvironments && appModel.environments.isEmpty()) {
                            "Loading…"
                        } else {
                            appModel.selectedEnvironmentName
                        },
                        style = DockTypography.Subheadline.copy(fontWeight = FontWeight.SemiBold),
                        color = Color.White,
                        maxLines = 1,
                        modifier = Modifier.weight(1f)
                    )
                    if (appModel.isLoadingEnvironments) {
                        DockSpinner(size = 14.dp, color = Color.White)
                    } else {
                        DockIcon(Icons.Rounded.KeyboardArrowDown, tint = Color.White, size = 18.dp)
                    }
                }
            }
        }

        val env = appModel.selectedEnvironment
        if (env != null) {
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val health = appModel.lastHealthStatus?.uppercase()
                if (!health.isNullOrBlank()) {
                    val isOk = health == "OK"
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(DockColors.InnerSurface)
                            .border(1.dp, DockColors.Hairline, CircleShape)
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        DockIcon(
                            Icons.Rounded.MonitorHeart,
                            tint = if (isOk) DockColors.Green else DockColors.TextSecondary,
                            size = 14.dp
                        )
                        DockText(
                            text = health,
                            style = DockTypography.Caption.copy(fontWeight = FontWeight.SemiBold),
                            color = if (isOk) DockColors.Green else DockColors.TextSecondary,
                            maxLines = 1
                        )
                    }
                }

                env.metadataChips.forEach { chip ->
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(DockColors.InnerSurface)
                            .border(1.dp, DockColors.Hairline, CircleShape)
                            .padding(horizontal = 11.dp, vertical = 6.dp)
                    ) {
                        DockText(
                            text = chip,
                            style = DockTypography.Caption,
                            color = DockColors.TextPrimary.copy(alpha = 0.88f),
                            maxLines = 1
                        )
                    }
                }
            }
        }

        val err = appModel.environmentError
        if (!err.isNullOrBlank()) {
            Spacer(Modifier.height(10.dp))
            DockText(
                text = err,
                style = DockTypography.Footnote,
                color = DockColors.Red
            )
        }
    }

    if (showEnvMenu) {
        DockActionMenuSheet(
            title = "Select Environment",
            onDismiss = { showEnvMenu = false }
        ) {
            appModel.environments.forEachIndexed { index, environment ->
                if (index > 0) DockHairlineDivider(startIndent = 18.dp)
                DockMenuItem(
                    title = environment.name,
                    subtitle = environment.metadataChips.firstOrNull(),
                    icon = Icons.Rounded.Public,
                    selected = appModel.selectedEnvironmentId == environment.id,
                    onClick = {
                        appModel.selectEnvironment(environment.id)
                        showEnvMenu = false
                    }
                )
            }
        }
    }

    if (showServerMenu) {
        DockActionMenuSheet(
            title = "Switch Server",
            onDismiss = { showServerMenu = false }
        ) {
            appModel.serverProfiles.forEachIndexed { index, profile ->
                if (index > 0) DockHairlineDivider(startIndent = 18.dp)
                DockMenuItem(
                    title = profile.name,
                    subtitle = profile.baseURL,
                    icon = Icons.Rounded.Dns,
                    selected = appModel.selectedProfileId == profile.id,
                    onClick = {
                        showServerMenu = false
                        if (profile.id != appModel.selectedProfileId) {
                            scope.launch {
                                appModel.selectServerProfile(profile.id, forceEnvironmentReset = true)
                            }
                        }
                    }
                )
            }
        }
    }
}
