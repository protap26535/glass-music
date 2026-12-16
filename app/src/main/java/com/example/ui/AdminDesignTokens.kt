package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Unified Design Tokens & Shared UI Primitives for the Glass Music Admin Panel.
 * Apple-inspired dark obsidian glass hierarchy with restrained contrast,
 * consistent spacing, hairline borders, and zero excessive decorative noise.
 */
internal object AdminPalette {
    val CanvasTop = Color(0xFF0A0F1A)
    val CanvasMid = Color(0xFF070B13)
    val CanvasBottom = Color(0xFF04060B)

    val DialogSurface = Color(0xFF111827)
    val ElevatedSurface = Color(0xFF161F30)
    val SubtleSurface = Color.White.copy(alpha = 0.045f)
    val InsetSurface = Color.Black.copy(alpha = 0.28f)

    val BorderHairline = Color.White.copy(alpha = 0.09f)
    val BorderMedium = Color.White.copy(alpha = 0.16f)

    val AccentPrimary = Color(0xFF38BDF8)
    val AccentPrimarySoft = Color(0xFF38BDF8).copy(alpha = 0.14f)
    val AccentSuccess = Color(0xFF34D399)
    val AccentSuccessSoft = Color(0xFF10B981).copy(alpha = 0.14f)
    val AccentWarning = Color(0xFFFBBF24)
    val AccentWarningSoft = Color(0xFFF59E0B).copy(alpha = 0.14f)
    val AccentDanger = Color(0xFFF87171)
    val AccentDangerSolid = Color(0xFFEF4444)
    val AccentDangerSoft = Color(0xFFEF4444).copy(alpha = 0.14f)
    val AccentLavender = Color(0xFFA78BFA)
    val AccentLavenderSoft = Color(0xFFA78BFA).copy(alpha = 0.14f)

    val TextPrimary = Color(0xFFF8FAFC)
    val TextSecondary = Color(0xFF94A3B8)
    val TextTertiary = Color(0xFF64748B)
}

@Composable
internal fun adminOutlinedFieldColors(
    accentColor: Color = AdminPalette.AccentPrimary
): TextFieldColors = OutlinedTextFieldDefaults.colors(
    focusedTextColor = AdminPalette.TextPrimary,
    unfocusedTextColor = AdminPalette.TextPrimary,
    focusedBorderColor = accentColor,
    unfocusedBorderColor = AdminPalette.BorderMedium,
    errorBorderColor = AdminPalette.AccentDangerSolid,
    focusedLabelColor = accentColor,
    unfocusedLabelColor = AdminPalette.TextSecondary,
    errorLabelColor = AdminPalette.AccentDanger,
    focusedPlaceholderColor = AdminPalette.TextTertiary,
    unfocusedPlaceholderColor = AdminPalette.TextTertiary,
    focusedContainerColor = AdminPalette.SubtleSurface,
    unfocusedContainerColor = Color.White.copy(alpha = 0.025f),
    cursorColor = accentColor
)

@Composable
internal fun AdminSurfaceCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 18.dp,
    tintColor: Color = Color.White,
    alpha: Float = 0.075f,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .liquidGlass(
                cornerRadius = cornerRadius,
                borderWidth = 0.75.dp,
                alpha = alpha,
                level = GlassLevel.SECONDARY,
                tintColor = tintColor,
                refractBackdrop = false
            )
            .padding(contentPadding),
        content = content
    )
}

@Composable
internal fun AdminSectionHeader(
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = AdminPalette.TextPrimary,
                fontSize = 15.5.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = (-0.2).sp
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    color = AdminPalette.TextSecondary,
                    fontSize = 12.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (trailing != null) {
            Spacer(modifier = Modifier.width(12.dp))
            trailing()
        }
    }
}

@Composable
internal fun AdminIconBadge(
    icon: ImageVector,
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 36.dp,
    iconSize: Dp = 18.dp,
    cornerRadius: Dp = 10.dp
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(cornerRadius))
            .background(tint.copy(alpha = 0.14f))
            .border(0.75.dp, tint.copy(alpha = 0.25f), RoundedCornerShape(cornerRadius)),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(iconSize)
        )
    }
}

@Composable
internal fun AdminStatusPill(
    label: String,
    color: Color,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(color.copy(alpha = 0.14f))
            .border(0.5.dp, color.copy(alpha = 0.35f), RoundedCornerShape(8.dp))
            .padding(horizontal = 7.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(11.dp)
            )
        }
        Text(
            text = label,
            color = color,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
internal fun AdminSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    accentColor: Color = AdminPalette.AccentPrimary,
    onClear: () -> Unit = { onQueryChange("") },
    onSearchAction: () -> Unit = {}
) {
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        placeholder = {
            Text(
                text = placeholder,
                color = AdminPalette.TextTertiary,
                fontSize = 13.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        leadingIcon = {
            Icon(
                imageVector = Icons.Default.Search,
                contentDescription = "Search",
                tint = accentColor.copy(alpha = 0.85f),
                modifier = Modifier.size(18.dp)
            )
        },
        trailingIcon = if (query.isNotEmpty()) {
            {
                IconButton(onClick = onClear) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Clear search",
                        tint = AdminPalette.TextSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        } else null,
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onSearchAction() }),
        colors = adminOutlinedFieldColors(accentColor),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier.heightIn(min = 48.dp)
    )
}

@Composable
internal fun AdminRefreshButton(
    isLoading: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accentColor: Color = AdminPalette.AccentPrimary
) {
    Surface(
        onClick = onClick,
        enabled = !isLoading,
        shape = RoundedCornerShape(14.dp),
        color = AdminPalette.SubtleSurface,
        border = BorderStroke(0.75.dp, AdminPalette.BorderHairline),
        modifier = modifier.size(48.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (isLoading) {
                CircularProgressIndicator(
                    color = accentColor,
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp
                )
            } else {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = "Refresh",
                    tint = AdminPalette.TextPrimary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
internal fun AdminEmptyStateCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    AdminSurfaceCard(
        modifier = modifier,
        alpha = 0.05f,
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 32.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.06f))
                    .border(0.75.dp, AdminPalette.BorderHairline, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = AdminPalette.TextSecondary,
                    modifier = Modifier.size(26.dp)
                )
            }
            Text(
                text = title,
                color = AdminPalette.TextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center
            )
            Text(
                text = subtitle,
                color = AdminPalette.TextSecondary,
                fontSize = 12.5.sp,
                textAlign = TextAlign.Center,
                lineHeight = 18.sp
            )
            if (!actionLabel.isNullOrBlank() && onAction != null) {
                Spacer(modifier = Modifier.height(4.dp))
                Button(
                    onClick = onAction,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AdminPalette.AccentPrimary,
                        contentColor = Color.Black
                    ),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    Text(
                        text = actionLabel,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

@Composable
internal fun AdminFilterPill(
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selectedColor: Color = AdminPalette.AccentPrimary
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = if (isSelected) selectedColor.copy(alpha = 0.16f) else AdminPalette.SubtleSurface,
        border = BorderStroke(
            width = if (isSelected) 1.dp else 0.75.dp,
            color = if (isSelected) selectedColor.copy(alpha = 0.65f) else AdminPalette.BorderHairline
        ),
        modifier = modifier.heightIn(min = 36.dp)
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                color = if (isSelected) selectedColor else AdminPalette.TextSecondary,
                fontSize = 12.sp,
                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1
            )
        }
    }
}
