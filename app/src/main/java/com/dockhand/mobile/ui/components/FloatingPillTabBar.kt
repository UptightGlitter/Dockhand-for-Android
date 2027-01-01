package com.dockhand.mobile.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dockhand.mobile.ui.theme.DockColors
import com.dockhand.mobile.ui.theme.DockTypography

enum class DockhandTab(val title: String, val icon: ImageVector) {
    DASHBOARD("Dashboard", Icons.Rounded.Speed),
    CONTAINERS("Containers", Icons.Rounded.Inventory2),
    STACKS("Stacks", Icons.Rounded.Layers),
    IMAGES("Images", Icons.Rounded.Collections),
    SETTINGS("Settings", Icons.Rounded.Settings)
}

/**
 * Solid docked bottom navigation bar for Android.
 * Extends cleanly into the system navigation bar inset so content never bleeds
 * behind the tab bar or behind Android's 3-button/gesture navigation bar.
 */
@Composable
fun FloatingPillTabBar(
    selectedTab: DockhandTab,
    onSelect: (DockhandTab) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(DockColors.BottomBarSurface)
            .navigationBarsPadding()
    ) {
        DockHairlineDivider()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(60.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            DockhandTab.entries.forEach { tab ->
                val isSelected = tab == selectedTab
                val tint = if (isSelected) DockColors.Blue else DockColors.TextSecondary
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .background(if (isSelected) DockColors.BlueTintBg.copy(alpha = 0.08f) else Color.Transparent)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { onSelect(tab) },
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.55f)
                            .height(2.dp)
                            .background(if (isSelected) DockColors.Blue else Color.Transparent)
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        DockIcon(
                            imageVector = tab.icon,
                            contentDescription = tab.title,
                            tint = tint,
                            size = 21.dp
                        )
                        Spacer(Modifier.height(3.dp))
                        DockText(
                            text = tab.title,
                            style = DockTypography.Caption2.copy(
                                fontSize = 10.5.sp,
                                letterSpacing = 0.sp,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium
                            ),
                            color = tint,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}
