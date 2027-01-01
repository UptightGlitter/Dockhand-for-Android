package com.dockhand.mobile.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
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

@Composable
fun FloatingPillTabBar(
    selectedTab: DockhandTab,
    onSelect: (DockhandTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val barShape = RoundedCornerShape(36.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .clip(barShape)
                .background(DockColors.GlassBarSurface)
                .border(
                    width = 1.dp,
                    brush = Brush.verticalGradient(
                        listOf(
                            Color.White.copy(alpha = 0.20f),
                            Color.White.copy(alpha = 0.06f)
                        )
                    ),
                    shape = barShape
                )
                .padding(horizontal = 6.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            DockhandTab.entries.forEach { tab ->
                val isSelected = tab == selectedTab
                val itemShape = RoundedCornerShape(28.dp)
                val tint = if (isSelected) DockColors.Blue else Color(0xFFE5E5EA)
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(itemShape)
                        .background(if (isSelected) Color.White.copy(alpha = 0.11f) else Color.Transparent)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { onSelect(tab) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    DockIcon(
                        imageVector = tab.icon,
                        contentDescription = tab.title,
                        tint = tint,
                        size = 22.dp
                    )
                    Spacer(Modifier.height(2.dp))
                    DockText(
                        text = tab.title,
                        style = DockTypography.Caption2.copy(
                            fontSize = 10.5.sp,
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
