package com.dockhand.mobile.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dockhand.mobile.R
import com.dockhand.mobile.data.models.SelfhstIconMatcher
import com.dockhand.mobile.state.AppModel
import com.dockhand.mobile.ui.theme.DockColors

/**
 * Renders the container's Dockhand app logo (selfh.st icon or custom override),
 * falling back cleanly to a subtle cube glyph when no logo matches.
 */
@Composable
fun DockContainerIcon(
    image: String,
    name: String,
    appModel: AppModel,
    modifier: Modifier = Modifier,
    size: Dp = 28.dp
) {
    val iconStore = appModel.iconStore
    val envId = appModel.selectedEnvironment?.id

    LaunchedEffect(appModel.connectionLoadId) {
        iconStore.ensureLoaded(appModel)
    }

    val override = iconStore.overrideFor(name)
    val isSelf = override == null && SelfhstIconMatcher.isDockhandImage(image)
    val isCustom = SelfhstIconMatcher.isCustomIconOverride(override)
    val selfhstRef = if (!isSelf && !isCustom) iconStore.resolveSelfhstRef(image, name) else null

    LaunchedEffect(selfhstRef, appModel.normalizedBaseUrl) {
        if (!selfhstRef.isNullOrEmpty()) {
            iconStore.requestSelfhst(selfhstRef, appModel)
        }
    }

    val customKey = if (isCustom) {
        iconStore.requestCustomContainerIcon(name, envId, appModel)
    } else null

    val bitmap = when {
        customKey != null -> iconStore.customBitmaps[customKey]
        selfhstRef != null -> iconStore.selfhstBitmaps[selfhstRef]
        else -> null
    }

    val boxShape = RoundedCornerShape(7.dp)
    Box(
        modifier = modifier
            .size(size)
            .clip(boxShape)
            .background(DockColors.InnerSurface)
            .border(1.dp, DockColors.Hairline, boxShape),
        contentAlignment = Alignment.Center
    ) {
        when {
            isSelf -> {
                Image(
                    painter = painterResource(R.drawable.ic_launcher_foreground),
                    contentDescription = "Dockhand",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(size)
                )
            }
            bitmap != null -> {
                Image(
                    bitmap = bitmap,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .size(size)
                        .padding(3.dp)
                )
            }
            else -> {
                DockIcon(
                    imageVector = Icons.Rounded.ViewInAr,
                    tint = DockColors.TextTertiary,
                    size = size * 0.60f
                )
            }
        }
    }
}
