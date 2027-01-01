package com.synoraide.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Shared palette for the Board Manager and Library Manager screens. */
object ManagerColors {
    val Background = Color(0xFF110F17)
    val Card = Color(0xFF1C1A25)
    val CardActive = Color(0xFF221D2E)
    val CardBorder = Color(0xFF2E2B38)
    val ChipBorder = Color(0xFF4A4458)
    val Primary = Color(0xFFD2B4FE)
    val OnPrimary = Color(0xFF2A1450)
    val Cyan = Color(0xFF01B6CE)
    val Orange = Color(0xFFFE9F0A)
    val OnOrange = Color(0xFF1A0F00)
    val Green = Color(0xFF4CD08A)
    val Danger = Color(0xFFFF6B8A)
    val TextPrimary = Color(0xFFEDE7F6)
    val TextSecondary = Color(0xFF9E98A8)
}

/** Screen title row with a search toggle and optional trailing actions. */
@Composable
fun ManagerHeader(
    title: String,
    searchActive: Boolean,
    onToggleSearch: () -> Unit,
    actions: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {}
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            color = ManagerColors.TextPrimary,
            letterSpacing = 0.5.sp,
            modifier = Modifier.weight(1f)
        )
        actions()
        IconButton(onClick = onToggleSearch) {
            Icon(
                imageVector = if (searchActive) Icons.Default.Close else Icons.Default.Search,
                contentDescription = if (searchActive) "Close search" else "Search",
                tint = ManagerColors.TextPrimary
            )
        }
    }
}

/** Capsule-shaped search field used under the header. */
@Composable
fun ManagerSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    onSearch: () -> Unit = {}
) {
    var isFocused by remember { mutableStateOf(false) }
    BasicTextField(
        value = query,
        onValueChange = onQueryChange,
        textStyle = TextStyle(color = ManagerColors.TextPrimary, fontSize = 14.sp),
        cursorBrush = SolidColor(ManagerColors.Primary),
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onSearch() }),
        modifier = modifier
            .fillMaxWidth()
            .height(42.dp)
            .onFocusChanged { isFocused = it.isFocused }
            .border(
                width = 1.dp,
                color = if (isFocused) ManagerColors.Primary else ManagerColors.CardBorder,
                shape = RoundedCornerShape(12.dp)
            )
            .background(ManagerColors.Card, RoundedCornerShape(12.dp)),
        decorationBox = { innerTextField ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = null,
                    tint = ManagerColors.TextSecondary,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (query.isEmpty()) {
                        Text(
                            text = placeholder,
                            color = ManagerColors.TextSecondary,
                            fontSize = 13.sp,
                            maxLines = 1
                        )
                    }
                    innerTextField()
                }
            }
        }
    )
}

/** Small uppercase label used above chip rows. */
@Composable
fun ManagerSectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text.uppercase(),
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        color = ManagerColors.TextSecondary,
        letterSpacing = 1.sp,
        modifier = modifier
    )
}

/** Pill-shaped filter chip. Selected chips take on the accent colour. */
@Composable
fun ManagerChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accent: Color = ManagerColors.Primary
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        color = if (selected) accent.copy(alpha = 0.18f) else Color.Transparent,
        border = BorderStroke(1.dp, if (selected) accent else ManagerColors.ChipBorder),
        modifier = modifier.height(32.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .padding(horizontal = 14.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) accent else ManagerColors.TextSecondary,
                maxLines = 1
            )
        }
    }
}

/** Coloured section title with a count badge, e.g. "ARDUINO 27". */
@Composable
fun ManagerSectionHeader(label: String, count: Int, accent: Color) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(width = 4.dp, height = 16.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(accent)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = label.uppercase(),
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            color = accent,
            letterSpacing = 0.8.sp
        )
        Spacer(modifier = Modifier.width(10.dp))
        ManagerStatusPill(text = "$count", fg = accent)
    }
}

/** Small rounded status tag (INSTALLED, ACTIVE, category, etc.). */
@Composable
fun ManagerStatusPill(
    text: String,
    fg: Color,
    modifier: Modifier = Modifier,
    bg: Color = fg.copy(alpha = 0.16f),
    icon: ImageVector? = null
) {
    Surface(
        shape = RoundedCornerShape(50),
        color = bg,
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (icon != null) {
                Icon(imageVector = icon, contentDescription = null, tint = fg, modifier = Modifier.size(10.dp))
                Spacer(modifier = Modifier.width(4.dp))
            }
            Text(
                text = text,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

enum class ManagerButtonStyle { Filled, Warning, Danger, Ghost }

/** Capsule action button used in card footers. */
@Composable
fun ManagerActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    style: ManagerButtonStyle = ManagerButtonStyle.Filled,
    enabled: Boolean = true
) {
    val alpha = if (enabled) 1f else 0.4f
    val filled = style == ManagerButtonStyle.Filled || style == ManagerButtonStyle.Warning
    val base = when (style) {
        ManagerButtonStyle.Filled -> ManagerColors.Primary
        ManagerButtonStyle.Warning -> ManagerColors.Orange
        ManagerButtonStyle.Danger -> ManagerColors.Danger
        ManagerButtonStyle.Ghost -> ManagerColors.TextSecondary
    }
    val contentColor = when (style) {
        ManagerButtonStyle.Filled -> ManagerColors.OnPrimary
        ManagerButtonStyle.Warning -> ManagerColors.OnOrange
        else -> base
    }
    val border: BorderStroke? = when (style) {
        ManagerButtonStyle.Danger -> BorderStroke(1.dp, ManagerColors.Danger.copy(alpha = 0.5f * alpha))
        ManagerButtonStyle.Ghost -> BorderStroke(1.dp, ManagerColors.ChipBorder.copy(alpha = alpha))
        else -> null
    }
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(50),
        color = if (filled) base.copy(alpha = alpha) else Color.Transparent,
        contentColor = contentColor.copy(alpha = alpha),
        border = border,
        modifier = modifier.height(30.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxHeight()
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (icon != null) {
                Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(12.dp))
                Spacer(modifier = Modifier.width(4.dp))
            }
            Text(text = text, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }
    }
}

/** Rounded square icon tile with a tinted background. */
@Composable
fun ManagerIconTile(icon: ImageVector, tint: Color, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(38.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(tint.copy(alpha = 0.14f)),
        contentAlignment = Alignment.Center
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
    }
}

/** Card with a coloured left accent strip. Highlighted cards get a purple border. */
@Composable
fun ManagerCard(
    accent: Color,
    highlighted: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(14.dp)
    Card(
        modifier = modifier
            .fillMaxWidth()
            .border(
                width = if (highlighted) 1.5.dp else 1.dp,
                color = if (highlighted) ManagerColors.Primary else ManagerColors.CardBorder,
                shape = shape
            ),
        shape = shape,
        colors = CardDefaults.cardColors(
            containerColor = if (highlighted) ManagerColors.CardActive else ManagerColors.Card
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(4.dp)
                    .background(accent)
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(14.dp),
                content = content
            )
        }
    }
}
