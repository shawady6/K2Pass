package com.shawady.vault.app

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * K2Pass theme: dark only (owner's choice). Deep navy background with one soft glow, a single card surface,
 * the violet -> cyan brand gradient, IBM Plex Sans Arabic and one vector icon set.
 * Every size and colour a screen uses comes from [K2] / [K2Type] in Design.kt.
 */
val BrandViolet = Color(0xFFA99BFF)
val BrandCyan = Color(0xFF4FD1FF)
val BrandBrush = Brush.linearGradient(listOf(BrandViolet, BrandCyan))

/** Semantic colours shared with the Windows app and the extension (same hex values in their CSS tokens). */
object K2Colors {
    val Weak = Color(0xFFFF727F)
    val Fair = Color(0xFFFFA94D)
    val Good = Color(0xFF8CE99A)
    val Strong = Color(0xFF51CF66)
    val Fav = Color(0xFFFFC76B)
    val OnPrimary = K2.Ink
    val NavBar = K2.NavBar
    val HeroBrush = Brush.linearGradient(listOf(Color(0xFF4A3FB5), Color(0xFF1E6FA0)))
}

private val DarkScheme = darkColorScheme(
    primary = K2.Primary,
    onPrimary = K2.Ink,
    primaryContainer = Color(0xFF2A2352),
    onPrimaryContainer = Color(0xFFE9E5FF),
    secondary = K2.Cyan,
    onSecondary = Color(0xFF062536),
    secondaryContainer = Color(0xFF1E2C4E),
    onSecondaryContainer = Color(0xFFDDE7FF),
    background = K2.Bg,
    onBackground = K2.Text,
    surface = K2.Card,
    onSurface = K2.Text,
    surfaceVariant = K2.Field,
    onSurfaceVariant = K2.Dim,
    surfaceContainerLowest = K2.Bg,
    surfaceContainerLow = Color(0xFF10162A),
    surfaceContainer = K2.Card,
    surfaceContainerHigh = Color(0xFF1A2137),
    surfaceContainerHighest = Color(0xFF222A43),
    outline = Color(0xFF39425E),
    outlineVariant = Color(0xFF262E47),
    error = K2.Danger,
    onError = K2.Ink,
)

private val base = Typography()
private fun TextStyle.plex(w: FontWeight? = null) = copy(fontFamily = K2Plex, fontWeight = w ?: fontWeight)

private val K2Typography = Typography(
    displayLarge = base.displayLarge.plex(), displayMedium = base.displayMedium.plex(), displaySmall = base.displaySmall.plex(),
    headlineLarge = base.headlineLarge.plex(FontWeight.Bold), headlineMedium = base.headlineMedium.plex(FontWeight.Bold),
    headlineSmall = base.headlineSmall.plex(FontWeight.Bold),
    titleLarge = base.titleLarge.plex(FontWeight.Bold), titleMedium = base.titleMedium.plex(FontWeight.Medium),
    titleSmall = base.titleSmall.plex(FontWeight.Medium),
    bodyLarge = base.bodyLarge.plex(), bodyMedium = base.bodyMedium.plex(), bodySmall = base.bodySmall.plex(),
    labelLarge = base.labelLarge.plex(FontWeight.Medium), labelMedium = base.labelMedium.plex(FontWeight.Medium),
    labelSmall = base.labelSmall.plex(FontWeight.Medium),
)

// extraSmall is what Material uses for text fields: leaving it at the 4dp default made them look square.
private val K2Shapes = Shapes(
    extraSmall = RoundedCornerShape(K2.FieldShape),
    small = RoundedCornerShape(K2.FieldShape),
    medium = RoundedCornerShape(K2.CardShape),
    large = RoundedCornerShape(K2.CardShape),
    extraLarge = RoundedCornerShape(24.dp),
)

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = DarkScheme, typography = K2Typography, shapes = K2Shapes) {
        // The UI is Arabic, so the layout is always right-to-left regardless of the device language.
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            Box(
                Modifier.fillMaxSize()
                    .background(K2.Bg)
                    .background(Brush.verticalGradient(listOf(Color(0xFF0D1226), K2.Bg, Color(0xFF080B16))))
                    .background(
                        Brush.radialGradient(
                            listOf(Color(0x2E4F46E5), Color.Transparent),
                            center = androidx.compose.ui.geometry.Offset(880f, 40f), radius = 1000f,
                        ),
                    ),
            ) {
                // The old Surface used to provide the default text colour; without it text fell back to black.
                CompositionLocalProvider(LocalContentColor provides K2.Text) { content() }
            }
        }
    }
}

/** The K2Pass padlock logo on its dark tile (same artwork as the launcher icon). */
@Composable
fun LogoMark(size: Dp = 64.dp) {
    Box(
        Modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.28f))
            .background(Brush.verticalGradient(listOf(Color(0xFF1A2145), Color(0xFF0B1024)))),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painter = painterResource(R.drawable.ic_launcher_foreground),
            contentDescription = null,
            modifier = Modifier.requiredSize(size * 1.12f),
        )
    }
}

/** Rounded tile with a tinted icon (item types, list leading icons). */
@Composable
fun IconTile(icon: ImageVector, tint: Color, size: Dp = 40.dp) {
    Box(
        Modifier.size(size).clip(RoundedCornerShape(size * 0.3f)).background(tint.copy(alpha = 0.16f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(size * 0.5f))
    }
}

private val avatarColors = listOf(
    0xFFA99BFF, 0xFF6FA8FF, 0xFF55CFFF, 0xFF7BE0C8, 0xFFC39BFF, 0xFF8FA6FF, 0xFF6FD3E8, 0xFF9C8CF0,
)

/** Letter tile for logins (colour derived from the name). */
@Composable
fun Avatar(name: String, size: Dp = 40.dp) {
    val c = Color(avatarColors[(name.hashCode() and 0x7fffffff) % avatarColors.size])
    Box(
        Modifier.size(size).clip(RoundedCornerShape(size * 0.3f)).background(c.copy(alpha = 0.16f)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            name.trim().take(1).uppercase().ifEmpty { "?" },
            style = K2Type.RowTitle.copy(fontSize = (size.value * 0.42f).sp, color = c),
        )
    }
}

/** Translucent card with a soft gradient border: the building block of every screen. */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    shape: Shape = RoundedCornerShape(K2.CardShape),
    content: @Composable ColumnScope.() -> Unit,
) {
    K2Card(modifier, onClick = onClick, content = content)
}

/** A titled card used to group related controls: label above the card, content inside. */
@Composable
fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        K2GroupHeader(title)
        K2Card(Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(K2.M)) { content() }
        }
    }
}
