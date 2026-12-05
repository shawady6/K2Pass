package com.shawady.vault.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * K2Pass design system: one spacing scale, one type scale, one set of shapes and one component per job.
 * Screens are built only from these pieces so that nothing on a screen is a one-off size or colour.
 */
object K2 {
    // Spacing (4 / 8 / 12 / 16 / 20 / 24). Screen edge = 16, gap between cards = 12, inside a card = 16.
    val Xs = 4.dp
    val S = 8.dp
    val M = 12.dp
    val L = 16.dp
    val Xl = 20.dp
    val Xxl = 24.dp

    // Shapes
    val CardShape = 20.dp
    val FieldShape = 14.dp
    val ChipShape = 18.dp
    val ButtonShape = 14.dp

    // Sizes
    val FieldHeight = 54.dp
    val ButtonHeight = 52.dp
    val RowHeight = 64.dp
    val ChipHeight = 36.dp
    val IconButtonSize = 40.dp
    val AvatarSize = 40.dp
    val BottomBarHeight = 64.dp
    val ScreenBottomSpace = 108.dp

    // Colours (dark only)
    val Bg = Color(0xFF0A0E1C)
    val Card = Color(0xFF151B2E)
    val Field = Color(0xFF1B2236)
    val NavBar = Color(0xFF111729)
    val Border = Color(0x14FFFFFF)
    val BorderStrong = Color(0x26FFFFFF)
    val Text = Color(0xFFF2F3FA)
    val Dim = Color(0xFF98A1BC)
    val Primary = Color(0xFFA99BFF)
    val Cyan = Color(0xFF4FD1FF)
    val Danger = Color(0xFFFF7A85)
    val Success = Color(0xFF5AD39A)
    val Ink = Color(0xFF0E1330)
}

val K2Plex = FontFamily(
    Font(R.font.plex_arabic_regular, FontWeight.Normal),
    Font(R.font.plex_arabic_medium, FontWeight.Medium),
    Font(R.font.plex_arabic_bold, FontWeight.Bold),
)

/** One type scale: title 22, section label 13, row title 15, row subtitle 13, body 14, caption 12. */
object K2Type {
    val Title = TextStyle(fontFamily = K2Plex, fontSize = 22.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold, color = K2.Text)
    val Section = TextStyle(fontFamily = K2Plex, fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium, color = K2.Dim)
    val RowTitle = TextStyle(fontFamily = K2Plex, fontSize = 15.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium, color = K2.Text)
    val RowSub = TextStyle(fontFamily = K2Plex, fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Normal, color = K2.Dim)
    val Body = TextStyle(fontFamily = K2Plex, fontSize = 14.sp, lineHeight = 21.sp, fontWeight = FontWeight.Normal, color = K2.Text)
    val Caption = TextStyle(fontFamily = K2Plex, fontSize = 12.sp, lineHeight = 17.sp, fontWeight = FontWeight.Normal, color = K2.Dim)
    val Button = TextStyle(fontFamily = K2Plex, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium)
    val Chip = TextStyle(fontFamily = K2Plex, fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium)
    val Mono = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.6.sp)
}

// ---------- structure ----------

/** Page header: title + optional count line + optional back arrow + trailing actions. Same height on every screen. */
@Composable
fun K2Header(
    title: String,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = if (onBack == null) 4.dp else 0.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            K2IconButton(K2Icons.Back, "رجوع", onBack)
            Spacer(Modifier.width(K2.Xs))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = K2Type.Title, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) Text(subtitle, style = K2Type.Caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        actions()
    }
}

/** Section label that sits above a card (never inside it). */
@Composable
fun K2GroupHeader(text: String, modifier: Modifier = Modifier) {
    Text(text, style = K2Type.Section, modifier = modifier.padding(start = 4.dp, bottom = K2.S))
}

/** The only card surface in the app: 20dp corners, 1dp hairline border, 16dp inside. */
@Composable
fun K2Card(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(K2.L),
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(K2.CardShape)
    val base = modifier
        .fillMaxWidth()
        .clip(shape)
        .background(K2.Card)
        .border(1.dp, K2.Border, shape)
    Column(if (onClick != null) base.clickable { onClick() } else base) {
        Column(Modifier.padding(contentPadding), verticalArrangement = Arrangement.spacedBy(K2.M)) { content() }
    }
}

/** Card whose rows provide their own padding (grouped list). */
@Composable
fun K2Group(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    K2Card(modifier, contentPadding = PaddingValues(0.dp)) { content() }
}

@Composable
fun K2Divider() {
    Box(Modifier.fillMaxWidth().height(1.dp).background(K2.Border))
}

/** One row inside a card: 40dp leading tile, title + subtitle, trailing content. 64dp tall. */
@Composable
fun K2Row(
    title: String,
    subtitle: String? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    minHeight: Dp = K2.RowHeight,
) {
    val row = Modifier
        .fillMaxWidth()
        .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
        .heightIn(min = minHeight)
        .padding(horizontal = K2.L, vertical = K2.M)
    Row(row, verticalAlignment = Alignment.CenterVertically) {
        if (leading != null) {
            leading()
            Spacer(Modifier.width(K2.M))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = K2Type.RowTitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) {
                Text(subtitle, style = K2Type.RowSub, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(K2.S))
            trailing()
        }
    }
}

@Composable
fun K2SwitchRow(title: String, subtitle: String? = null, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = K2.L, vertical = K2.S),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = K2Type.RowTitle)
            if (subtitle != null) Text(subtitle, style = K2Type.RowSub, maxLines = 2)
        }
        Spacer(Modifier.width(K2.M))
        Switch(
            checked = checked, onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = K2.Ink,
                checkedTrackColor = K2.Primary,
                checkedBorderColor = Color.Transparent,
                uncheckedThumbColor = K2.Dim,
                uncheckedTrackColor = Color(0xFF232B44),
                uncheckedBorderColor = Color.Transparent,
            ),
        )
    }
}

@Composable
fun K2Chevron() {
    Text("‹", style = K2Type.RowTitle, color = K2.Dim.copy(alpha = 0.7f))
}

@Composable
fun K2Empty(title: String, subtitle: String? = null, icon: ImageVector = K2Icons.Vault) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = K2.Xl, vertical = K2.Xxl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(K2.S),
    ) {
        Icon(icon, contentDescription = null, tint = K2.Dim.copy(alpha = 0.5f), modifier = Modifier.size(36.dp))
        Text(title, style = K2Type.RowTitle, color = K2.Dim)
        if (subtitle != null) Text(subtitle, style = K2Type.Caption, color = K2.Dim.copy(alpha = 0.8f))
    }
}

// ---------- controls ----------

@Composable
fun K2IconButton(icon: ImageVector, description: String?, onClick: () -> Unit, tint: Color = K2.Dim) {
    IconButton(onClick = onClick, modifier = Modifier.size(K2.IconButtonSize)) {
        Icon(icon, contentDescription = description, tint = tint, modifier = Modifier.size(22.dp))
    }
}

/** One chip: 36dp tall, 18dp corners. Selected = violet tint, unselected = quiet grey. */
@Composable
fun K2Chip(text: String, selected: Boolean, icon: ImageVector? = null, onClick: () -> Unit) {
    val shape = RoundedCornerShape(K2.ChipShape)
    Row(
        Modifier
            .height(K2.ChipHeight)
            .clip(shape)
            .background(if (selected) K2.Primary.copy(alpha = 0.16f) else Color(0x0DFFFFFF))
            .border(1.dp, if (selected) K2.Primary.copy(alpha = 0.45f) else K2.Border, shape)
            .clickable { onClick() }
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (icon != null) Icon(icon, contentDescription = null, tint = if (selected) K2.Primary else K2.Dim, modifier = Modifier.size(16.dp))
        Text(text, style = K2Type.Chip, color = if (selected) K2.Primary else K2.Dim, maxLines = 1)
    }
}

/** Horizontal, edge-to-edge chip strip with a consistent 16dp gutter. */
@Composable
fun K2ChipStrip(content: @Composable RowScope.() -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(K2.S),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

@Composable
fun K2PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
) {
    val shape = RoundedCornerShape(K2.ButtonShape)
    Row(
        modifier
            .height(K2.ButtonHeight)
            .clip(shape)
            .background(BrandBrush)
            .alpha(if (enabled) 1f else 0.45f)
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = K2.Xl),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = K2.Ink, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(K2.S))
        }
        Text(text, style = K2Type.Button, color = K2.Ink, maxLines = 1)
    }
}

@Composable
fun K2SecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
) {
    val shape = RoundedCornerShape(K2.ButtonShape)
    Row(
        modifier
            .height(K2.ButtonHeight)
            .clip(shape)
            .background(Color(0x0AFFFFFF))
            .border(1.dp, K2.BorderStrong, shape)
            .alpha(if (enabled) 1f else 0.45f)
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = K2.L),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = K2.Primary, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(K2.S))
        }
        Text(text, style = K2Type.Button.copy(color = K2.Primary), maxLines = 1)
    }
}

/** Inline text action (used where a full button would be too heavy). */
@Composable
fun K2TextAction(text: String, onClick: () -> Unit, enabled: Boolean = true, danger: Boolean = false) {
    Text(
        text,
        style = K2Type.Chip,
        color = (if (danger) K2.Danger else K2.Primary).let { if (enabled) it else it.copy(alpha = 0.45f) },
        modifier = Modifier
            .clip(RoundedCornerShape(K2.S))
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = K2.S, vertical = 6.dp),
    )
}

/** Text field: label above, 54dp box, focus ring in violet. The label never disappears. */
@Composable
fun K2Field(
    label: String?,
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    secret: Boolean = false,
    show: Boolean = false,
    onToggleShow: (() -> Unit)? = null,
    singleLine: Boolean = true,
    minLines: Int = 1,
    enabled: Boolean = true,
    keyboardType: KeyboardType = KeyboardType.Text,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(K2.FieldShape)
    Column(modifier) {
        if (label != null) {
            Text(label, style = K2Type.Section, modifier = Modifier.padding(start = 4.dp, bottom = 6.dp))
        }
        BasicTextField(
            value = value,
            onValueChange = onChange,
            enabled = enabled,
            singleLine = singleLine,
            minLines = if (singleLine) 1 else minLines,
            maxLines = if (singleLine) 1 else Int.MAX_VALUE,
            textStyle = K2Type.Body,
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
            visualTransformation = if (secret && !show) PasswordVisualTransformation() else VisualTransformation.None,
            cursorBrush = SolidColor(K2.Primary),
            interactionSource = interaction,
            modifier = Modifier.fillMaxWidth(),
            decorationBox = { inner ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = K2.FieldHeight)
                        .clip(shape)
                        .background(K2.Field)
                        .border(1.dp, if (focused) K2.Primary.copy(alpha = 0.8f) else Color.Transparent, shape)
                        .padding(horizontal = 14.dp, vertical = if (singleLine) 0.dp else 12.dp),
                    verticalAlignment = if (singleLine) Alignment.CenterVertically else Alignment.Top,
                ) {
                    if (leading != null) {
                        leading()
                        Spacer(Modifier.width(K2.S))
                    }
                    Box(Modifier.weight(1f)) {
                        if (value.isEmpty() && placeholder != null) {
                            Text(placeholder, style = K2Type.Body, color = K2.Dim.copy(alpha = 0.75f))
                        }
                        inner()
                    }
                    if (onToggleShow != null) {
                        Spacer(Modifier.width(K2.Xs))
                        IconButton(onClick = onToggleShow, modifier = Modifier.size(32.dp)) {
                            Icon(
                                if (show) EyeIcons.EyeOff else EyeIcons.Eye,
                                contentDescription = if (show) "إخفاء" else "إظهار",
                                tint = K2.Dim, modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                    if (trailing != null) {
                        Spacer(Modifier.width(K2.Xs))
                        trailing()
                    }
                }
            },
        )
    }
}

/** Numeric stepper used instead of a slider (precise, no drag target to miss). */
@Composable
fun K2Stepper(value: Int, min: Int, max: Int, onChange: (Int) -> Unit, label: String, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 56.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = K2Type.RowTitle)
            Text("$value", style = K2Type.Caption, color = K2.Primary)
        }
        StepButton("−", enabled = value > min) { onChange(value - 1) }
        Spacer(Modifier.width(K2.S))
        StepButton("+", enabled = value < max) { onChange(value + 1) }
    }
}

@Composable
private fun StepButton(sign: String, enabled: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Box(
        Modifier
            .size(40.dp)
            .clip(shape)
            .background(Color(0x0DFFFFFF))
            .border(1.dp, K2.Border, shape)
            .alpha(if (enabled) 1f else 0.4f)
            .clickable(enabled = enabled) { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Text(sign, style = K2Type.RowTitle.copy(fontSize = 18.sp), color = K2.Primary)
    }
}

/** Small status pill, e.g. a strength label. */
@Composable
fun K2Badge(text: String, color: Color) {
    Box(
        Modifier
            .clip(RoundedCornerShape(K2.ChipShape))
            .background(color.copy(alpha = 0.16f))
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Text(text, style = K2Type.Caption.copy(color = color, fontWeight = FontWeight.Medium))
    }
}

    /** 12 item types as one even 3-column grid (also used by the editor to change the type). */
@Composable
fun TypeGridDialog(selected: String?, onPick: (String) -> Unit, onClose: () -> Unit) {
    AlertDialog(
    onDismissRequest = onClose,
    shape = RoundedCornerShape(24.dp),
    containerColor = K2.Card,
    titleContentColor = K2.Text,
    textContentColor = K2.Dim,
    title = { Text(if (selected == null) "إضافة عنصر" else "نوع العنصر", style = K2Type.RowTitle.copy(fontSize = 18.sp)) },
    text = {
        Column(verticalArrangement = Arrangement.spacedBy(K2.S)) {
        for (row in EntryTypes.all.chunked(3)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(K2.S)) {
            for (t in row) {
                val shape = RoundedCornerShape(16.dp)
                val on = t.id == selected
                Column(
                Modifier
                    .weight(1f)
                    .height(84.dp)
                    .clip(shape)
                    .background(if (on) K2.Primary.copy(alpha = 0.14f) else Color(0x0AFFFFFF))
                    .border(1.dp, if (on) K2.Primary.copy(alpha = 0.5f) else K2.Border, shape)
                    .clickable { onPick(t.id) },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                ) {
                IconTile(t.icon, t.color, 34.dp)
                Spacer(Modifier.height(6.dp))
                Text(t.short, style = K2Type.Caption, maxLines = 1)
                }
            }
            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        }
    },
    confirmButton = { TextButton(onClick = onClose) { Text("إلغاء", style = K2Type.Chip, color = K2.Primary) } },
    )
}
