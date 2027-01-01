package com.dockhand.mobile.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.dockhand.mobile.ui.theme.DockColors
import com.dockhand.mobile.ui.theme.DockTypography

@Composable
fun DockText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = DockTypography.Body,
    color: Color = style.color,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Ellipsis
) {
    BasicText(
        text = text,
        modifier = modifier,
        style = style.copy(color = color),
        maxLines = maxLines,
        overflow = overflow
    )
}

@Composable
fun DockIcon(
    imageVector: ImageVector,
    contentDescription: String? = null,
    modifier: Modifier = Modifier,
    tint: Color = DockColors.TextPrimary,
    size: Dp = 20.dp
) {
    Image(
        painter = rememberVectorPainter(imageVector),
        contentDescription = contentDescription,
        modifier = modifier.size(size),
        colorFilter = ColorFilter.tint(tint)
    )
}

@Composable
fun DockCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 12.dp,
    backgroundColor: Color = DockColors.CardSurface,
    borderColor: Color = DockColors.Hairline,
    contentPadding: PaddingValues = PaddingValues(14.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(cornerRadius)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(backgroundColor)
            .border(1.dp, borderColor, shape)
            .padding(contentPadding),
        content = content
    )
}

@Composable
fun DockGroupedSection(
    title: String? = null,
    footer: String? = null,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (!title.isNullOrBlank()) {
            DockText(
                text = title.uppercase(),
                style = DockTypography.Caption2,
                color = DockColors.TextSecondary,
                modifier = Modifier.padding(start = 4.dp)
            )
        }
        val shape = RoundedCornerShape(12.dp)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(DockColors.CardSurface)
                .border(1.dp, DockColors.Hairline, shape),
            content = content
        )
        if (!footer.isNullOrBlank()) {
            DockText(
                text = footer,
                style = DockTypography.Caption,
                color = DockColors.TextSecondary,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }
    }
}

@Composable
fun DockHairlineDivider(
    modifier: Modifier = Modifier,
    startIndent: Dp = 0.dp
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = startIndent)
            .height(1.dp)
            .background(DockColors.Separator)
    )
}

@Composable
fun DockClickableSurface(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = RoundedCornerShape(10.dp),
    backgroundColor: Color = Color.Transparent,
    borderColor: Color = Color.Transparent,
    content: @Composable BoxScope.() -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    Box(
        modifier = modifier
            .alpha(if (enabled) (if (pressed) 0.72f else 1f) else 0.40f)
            .clip(shape)
            .background(backgroundColor)
            .then(if (borderColor != Color.Transparent) Modifier.border(1.dp, borderColor, shape) else Modifier)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                onClick = onClick
            ),
        content = content
    )
}

@Composable
fun DockCircleIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color = DockColors.TextPrimary,
    size: Dp = 36.dp
) {
    DockClickableSurface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(9.dp),
        backgroundColor = DockColors.InnerSurface,
        borderColor = DockColors.Hairline,
        modifier = modifier.size(size)
    ) {
        DockIcon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            size = 19.dp,
            modifier = Modifier.align(Alignment.Center)
        )
    }
}

@Composable
fun DockPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    isLoading: Boolean = false,
    backgroundColor: Color = DockColors.InnerSurface,
    contentColor: Color = DockColors.TextPrimary,
    borderColor: Color = DockColors.HairlineStrong
) {
    DockClickableSurface(
        onClick = onClick,
        enabled = enabled && !isLoading,
        shape = RoundedCornerShape(10.dp),
        backgroundColor = backgroundColor,
        borderColor = borderColor,
        modifier = modifier.defaultMinSize(minHeight = 42.dp)
    ) {
        Row(
            modifier = Modifier
                .align(Alignment.Center)
                .padding(horizontal = 14.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isLoading) {
                DockSpinner(size = 17.dp, color = contentColor)
            } else {
                if (icon != null) {
                    DockIcon(icon, tint = contentColor, size = 17.dp)
                    Spacer(Modifier.width(8.dp))
                }
                DockText(
                    text = text,
                    style = DockTypography.Headline.copy(fontSize = 14.sp),
                    color = contentColor,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
fun DockActionGridTile(
    title: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isLoading: Boolean = false,
    prominent: Boolean = false,
    destructive: Boolean = false
) {
    val bg = when {
        prominent -> DockColors.BlueDeep
        destructive -> DockColors.DestructiveSurface
        else -> DockColors.InnerSurface
    }
    val fg = when {
        prominent -> Color.White
        destructive -> DockColors.Red
        else -> DockColors.TextPrimary
    }
    val border = when {
        prominent -> DockColors.Blue
        destructive -> DockColors.Red.copy(alpha = 0.28f)
        else -> DockColors.HairlineStrong
    }
    DockClickableSurface(
        onClick = onClick,
        enabled = enabled && !isLoading,
        shape = RoundedCornerShape(10.dp),
        backgroundColor = bg,
        borderColor = border,
        modifier = modifier.height(58.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            if (isLoading) {
                DockSpinner(size = 17.dp, color = fg)
            } else {
                DockIcon(icon, tint = fg, size = 18.dp)
            }
            Spacer(Modifier.height(4.dp))
            DockText(
                text = title,
                style = DockTypography.Caption.copy(fontWeight = FontWeight.Medium, fontSize = 11.5.sp),
                color = fg,
                maxLines = 1
            )
        }
    }
}

@Composable
fun DockSpinner(
    modifier: Modifier = Modifier,
    size: Dp = 18.dp,
    color: Color = DockColors.TextSecondary,
    strokeWidth: Dp = 2.dp
) {
    val transition = rememberInfiniteTransition(label = "spinner")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(850, easing = LinearEasing)),
        label = "angle"
    )
    Canvas(modifier = modifier.size(size)) {
        drawArc(
            color = color.copy(alpha = 0.22f),
            startAngle = 0f,
            sweepAngle = 360f,
            useCenter = false,
            style = Stroke(width = strokeWidth.toPx(), cap = StrokeCap.Round)
        )
        drawArc(
            color = color,
            startAngle = angle,
            sweepAngle = 110f,
            useCenter = false,
            style = Stroke(width = strokeWidth.toPx(), cap = StrokeCap.Round)
        )
    }
}

@Composable
fun DockProgressBar(
    progress: Float,
    modifier: Modifier = Modifier,
    tint: Color = DockColors.Green,
    trackColor: Color = DockColors.InnerSurfaceStrong,
    height: Dp = 5.dp
) {
    val clamped = progress.coerceIn(0f, 1f)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(3.dp))
            .background(trackColor)
    ) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(clamped)
                .clip(RoundedCornerShape(3.dp))
                .background(tint)
        )
    }
}

@Composable
fun DockToggle(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val trackColor by animateColorAsState(
        if (checked) DockColors.Blue else DockColors.InnerSurfaceStrong,
        label = "toggleTrack"
    )
    val thumbOffset by animateDpAsState(if (checked) 18.dp else 0.dp, label = "toggleThumb")
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .alpha(if (enabled) 1f else 0.45f)
            .size(width = 44.dp, height = 26.dp)
            .clip(RoundedCornerShape(13.dp))
            .background(trackColor)
            .border(1.dp, if (checked) DockColors.Blue else DockColors.HairlineStrong, RoundedCornerShape(13.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled
            ) { onCheckedChange(!checked) }
            .padding(3.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .size(20.dp)
                .clip(CircleShape)
                .background(Color.White)
        )
    }
}

@Composable
fun <T> DockSegmentedControl(
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(9.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(DockColors.InnerSurface)
            .border(1.dp, DockColors.Hairline, shape)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        options.forEach { option ->
            val isSelected = option == selected
            val segShape = RoundedCornerShape(7.dp)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(32.dp)
                    .clip(segShape)
                    .background(if (isSelected) DockColors.BlueDeep else Color.Transparent)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { onSelect(option) },
                contentAlignment = Alignment.Center
            ) {
                DockText(
                    text = label(option),
                    style = DockTypography.Caption.copy(
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        fontSize = 12.5.sp
                    ),
                    color = if (isSelected) Color.White else DockColors.TextSecondary,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
fun DockSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(10.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(40.dp)
            .clip(shape)
            .background(DockColors.CardSurface)
            .border(1.dp, DockColors.Hairline, shape)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        DockIcon(Icons.Rounded.Search, tint = DockColors.TextSecondary, size = 18.dp)
        Spacer(Modifier.width(8.dp))
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (query.isEmpty()) {
                DockText(
                    text = placeholder,
                    style = DockTypography.Subheadline,
                    color = DockColors.TextTertiary,
                    maxLines = 1
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = DockTypography.Subheadline.copy(color = DockColors.TextPrimary),
                cursorBrush = SolidColor(DockColors.Blue),
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (query.isNotEmpty()) {
            Spacer(Modifier.width(6.dp))
            DockClickableSurface(
                onClick = { onQueryChange("") },
                shape = RoundedCornerShape(6.dp),
                backgroundColor = DockColors.InnerSurfaceStrong,
                modifier = Modifier.size(22.dp)
            ) {
                DockIcon(
                    Icons.Rounded.Close,
                    tint = DockColors.TextSecondary,
                    size = 14.dp,
                    modifier = Modifier.align(Alignment.Center)
                )
            }
        }
    }
}

@Composable
fun DockTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    label: String? = null,
    singleLine: Boolean = true,
    minLines: Int = 1,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    textStyle: TextStyle = DockTypography.Body,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    enabled: Boolean = true
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        if (!label.isNullOrBlank()) {
            DockText(
                text = label,
                style = DockTypography.Caption,
                color = DockColors.TextSecondary,
                modifier = Modifier.padding(start = 2.dp)
            )
        }
        val shape = RoundedCornerShape(9.dp)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(DockColors.InnerSurface)
                .border(1.dp, DockColors.HairlineStrong, shape)
                .padding(horizontal = 12.dp, vertical = 11.dp),
            contentAlignment = if (singleLine) Alignment.CenterStart else Alignment.TopStart
        ) {
            if (value.isEmpty()) {
                DockText(
                    text = placeholder,
                    style = textStyle,
                    color = DockColors.TextTertiary,
                    maxLines = if (singleLine) 1 else 3
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                enabled = enabled,
                singleLine = singleLine,
                minLines = minLines,
                maxLines = maxLines,
                textStyle = textStyle.copy(color = DockColors.TextPrimary),
                cursorBrush = SolidColor(DockColors.Blue),
                visualTransformation = visualTransformation,
                keyboardOptions = keyboardOptions,
                keyboardActions = keyboardActions,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

/**
 * Compact docked Android Top App Bar for detail screens.
 */
@Composable
fun DockDetailTopBar(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    trailing: (@Composable RowScope.() -> Unit)? = null
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(DockColors.TopBarSurface)
            .statusBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            DockClickableSurface(
                onClick = onBack,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.size(38.dp)
            ) {
                DockIcon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back",
                    tint = DockColors.TextPrimary,
                    size = 21.dp,
                    modifier = Modifier.align(Alignment.Center)
                )
            }
            Spacer(Modifier.width(8.dp))
            DockText(
                text = title,
                style = DockTypography.Title3,
                maxLines = 1,
                modifier = Modifier.weight(1f)
            )
            if (trailing != null) {
                Spacer(Modifier.width(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), content = trailing)
            }
        }
        DockHairlineDivider()
    }
}

/**
 * Compact docked Android Top App Bar for top-level tabs.
 */
@Composable
fun DockLargeTopHeader(
    title: String,
    modifier: Modifier = Modifier,
    actions: (@Composable RowScope.() -> Unit)? = null
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(DockColors.TopBarSurface)
            .statusBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            DockText(
                text = title,
                style = DockTypography.LargeTitle,
                maxLines = 1,
                modifier = Modifier.weight(1f)
            )
            if (actions != null) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    content = actions
                )
            }
        }
        DockHairlineDivider()
    }
}

@Composable
fun DockStatusBanner(
    text: String,
    tint: Color,
    backgroundColor: Color,
    icon: ImageVector? = null,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(10.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(backgroundColor)
            .border(1.dp, tint.copy(alpha = 0.28f), shape)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (icon != null) {
            DockIcon(icon, tint = tint, size = 18.dp)
        }
        DockText(
            text = text,
            style = DockTypography.Subheadline.copy(fontWeight = FontWeight.Medium),
            color = tint
        )
    }
}

@Composable
fun DockChevron(modifier: Modifier = Modifier) {
    DockIcon(
        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
        tint = DockColors.TextTertiary,
        size = 18.dp,
        modifier = modifier
    )
}

@Composable
fun DockConfirmDialog(
    title: String,
    message: String,
    confirmTitle: String,
    isDestructive: Boolean = false,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val parentNavBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val parentStatusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        val dialogNavBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val dialogStatusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        val safeNavBottom = maxOf(parentNavBottom, dialogNavBottom)
        val safeStatusTop = maxOf(parentStatusTop, dialogStatusTop)

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.68f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                )
                .padding(top = safeStatusTop, bottom = safeNavBottom)
                .padding(horizontal = 24.dp),
            contentAlignment = Alignment.Center
        ) {
            val shape = RoundedCornerShape(14.dp)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .background(DockColors.CardSurfaceElevated)
                    .border(1.dp, DockColors.HairlineStrong, shape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {}
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                DockText(text = title, style = DockTypography.Title3)
                DockText(text = message, style = DockTypography.Subheadline, color = DockColors.TextSecondary)
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    DockPillButton(
                        text = "Cancel",
                        onClick = onDismiss,
                        backgroundColor = DockColors.InnerSurface,
                        contentColor = DockColors.TextPrimary,
                        borderColor = DockColors.HairlineStrong,
                        modifier = Modifier.weight(1f)
                    )
                    DockPillButton(
                        text = confirmTitle,
                        onClick = onConfirm,
                        backgroundColor = if (isDestructive) DockColors.Red else DockColors.BlueDeep,
                        contentColor = Color.White,
                        borderColor = Color.Transparent,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
fun DockSheetDialog(
    title: String,
    onDismiss: () -> Unit,
    leadingText: String? = null,
    onLeading: (() -> Unit)? = null,
    trailingText: String? = null,
    trailingEnabled: Boolean = true,
    onTrailing: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val parentNavBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val parentStatusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        val dialogNavBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val dialogStatusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        val dialogImeBottom = WindowInsets.ime.asPaddingValues().calculateBottomPadding()
        val safeStatusTop = maxOf(parentStatusTop, dialogStatusTop)
        val safeBottom = maxOf(parentNavBottom, dialogNavBottom, dialogImeBottom)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(DockColors.Background)
                .padding(bottom = safeBottom)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(DockColors.TopBarSurface)
                    .padding(top = safeStatusTop)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (leadingText != null && onLeading != null) {
                        DockClickableSurface(onClick = onLeading, shape = RoundedCornerShape(8.dp)) {
                            DockText(
                                text = leadingText,
                                style = DockTypography.Body.copy(fontWeight = FontWeight.Medium),
                                color = DockColors.TextSecondary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                            )
                        }
                    } else {
                        DockClickableSurface(
                            onClick = onDismiss,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.size(38.dp)
                        ) {
                            DockIcon(
                                Icons.Rounded.Close,
                                contentDescription = "Close",
                                tint = DockColors.TextPrimary,
                                size = 20.dp,
                                modifier = Modifier.align(Alignment.Center)
                            )
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    DockText(
                        text = title,
                        style = DockTypography.Title3,
                        maxLines = 1,
                        modifier = Modifier.weight(1f)
                    )
                    if (trailingText != null && onTrailing != null) {
                        DockClickableSurface(
                            onClick = onTrailing,
                            enabled = trailingEnabled,
                            shape = RoundedCornerShape(8.dp),
                            backgroundColor = if (trailingEnabled) DockColors.BlueDeep else DockColors.InnerSurface
                        ) {
                            DockText(
                                text = trailingText,
                                style = DockTypography.Subheadline.copy(fontWeight = FontWeight.SemiBold),
                                color = if (trailingEnabled) Color.White else DockColors.TextTertiary,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                            )
                        }
                    }
                }
                DockHairlineDivider()
            }
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .weight(1f),
                content = content
            )
        }
    }
}

@Composable
fun DockActionMenuSheet(
    title: String,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    // Capture reliable system bar insets from the Activity window before entering Dialog,
    // since edge-to-edge Dialog windows on some OEMs (e.g. Samsung One UI) report 0 navBar insets.
    val parentNavBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val parentStatusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        val dialogNavBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val dialogStatusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        val dialogImeBottom = WindowInsets.ime.asPaddingValues().calculateBottomPadding()
        val safeNavBottom = maxOf(parentNavBottom, dialogNavBottom)
        val safeStatusTop = maxOf(parentStatusTop, dialogStatusTop)
        val safeBottom = maxOf(safeNavBottom, dialogImeBottom)

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.65f))
                .padding(top = safeStatusTop + 24.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                ),
            contentAlignment = Alignment.BottomCenter
        ) {
            val shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 560.dp)
                    .clip(shape)
                    .background(DockColors.CardSurfaceElevated)
                    .border(1.dp, DockColors.HairlineStrong, shape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {}
                    .padding(bottom = safeBottom + 12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp, bottom = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 36.dp, height = 4.dp)
                            .clip(CircleShape)
                            .background(DockColors.HairlineStrong)
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    DockText(
                        text = title,
                        style = DockTypography.Headline,
                        modifier = Modifier.weight(1f)
                    )
                    DockClickableSurface(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier.size(30.dp)
                    ) {
                        DockIcon(
                            Icons.Rounded.Close,
                            tint = DockColors.TextSecondary,
                            size = 18.dp,
                            modifier = Modifier.align(Alignment.Center)
                        )
                    }
                }
                DockHairlineDivider()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(vertical = 4.dp),
                    content = content
                )
            }
        }
    }
}

@Composable
fun DockMenuItem(
    title: String,
    onClick: () -> Unit,
    selected: Boolean = false,
    destructive: Boolean = false,
    icon: ImageVector? = null,
    subtitle: String? = null
) {
    DockClickableSurface(
        onClick = onClick,
        shape = RectangleShape,
        backgroundColor = if (selected) DockColors.BlueTintBg else Color.Transparent,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (icon != null) {
                DockIcon(
                    imageVector = icon,
                    tint = if (destructive) DockColors.Red else if (selected) DockColors.Blue else DockColors.TextSecondary,
                    size = 19.dp
                )
                Spacer(Modifier.width(12.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                DockText(
                    text = title,
                    style = DockTypography.Body.copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal),
                    color = if (destructive) DockColors.Red else if (selected) DockColors.Blue else DockColors.TextPrimary
                )
                if (!subtitle.isNullOrBlank()) {
                    DockText(
                        text = subtitle,
                        style = DockTypography.Caption,
                        color = DockColors.TextSecondary
                    )
                }
            }
            if (selected) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(DockColors.Blue)
                )
            }
        }
    }
}
