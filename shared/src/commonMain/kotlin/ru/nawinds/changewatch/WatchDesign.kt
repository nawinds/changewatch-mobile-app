package ru.nawinds.changewatch

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val iconBackground = Color(0xFF151B2C)
private val iconForeground = Color(0xFFD8FA88)

private val daylight = lightColorScheme(
    primary = Color(0xFF304F3E),
    onPrimary = Color(0xFFFFFEFA),
    primaryContainer = Color(0xFFE4EBE0),
    onPrimaryContainer = Color(0xFF253E30),
    secondary = Color(0xFF59664F),
    secondaryContainer = Color(0xFFE7ECDD),
    onSecondaryContainer = Color(0xFF30452B),
    background = Color(0xFFFAF8F3),
    onBackground = Color(0xFF262923),
    surface = Color(0xFFFAF8F3),
    onSurface = Color(0xFF262923),
    surfaceContainerHigh = Color(0xFFF0EDE5),
    surfaceVariant = Color(0xFFF0EDE5),
    onSurfaceVariant = Color(0xFF5C6056),
    outline = Color(0xFF75796D),
    outlineVariant = Color(0xFFDAD9CE),
    error = Color(0xFF9A3831),
    errorContainer = Color(0xFFF6E7E1),
    onErrorContainer = Color(0xFF74332B),
)

private val nighttime = darkColorScheme(
    primary = Color(0xFFB8D3B7),
    onPrimary = Color(0xFF253C2D),
    primaryContainer = Color(0xFF304435),
    onPrimaryContainer = Color(0xFFDAEAD8),
    secondary = Color(0xFFBCC7AD),
    secondaryContainer = Color(0xFF343E2F),
    onSecondaryContainer = Color(0xFFE0EAD3),
    background = Color(0xFF1B1E19),
    onBackground = Color(0xFFF0EFE6),
    surface = Color(0xFF1B1E19),
    onSurface = Color(0xFFF0EFE6),
    surfaceContainerHigh = Color(0xFF2C3228),
    surfaceVariant = Color(0xFF272C24),
    onSurfaceVariant = Color(0xFFBFC4B6),
    outline = Color(0xFF9CA292),
    outlineVariant = Color(0xFF3D4438),
    error = Color(0xFFFFB4AB),
    errorContainer = Color(0xFF482C28),
    onErrorContainer = Color(0xFFFFDAD6),
)

private val baseType = Typography()
private val watchType = Typography(
    displaySmall = baseType.displaySmall.copy(
        fontFamily = FontFamily.Serif, fontWeight = FontWeight.Normal, fontSize = 42.sp,
        lineHeight = 46.sp, letterSpacing = (-1.25).sp,
    ),
    headlineLarge = baseType.headlineLarge.copy(
        fontFamily = FontFamily.Serif, fontWeight = FontWeight.Normal, fontSize = 34.sp,
        lineHeight = 39.sp, letterSpacing = (-0.8).sp,
    ),
    titleLarge = baseType.titleLarge.copy(fontWeight = FontWeight.Medium, letterSpacing = (-0.35).sp),
    titleMedium = baseType.titleMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp),
    bodyLarge = baseType.bodyLarge.copy(letterSpacing = 0.sp),
    bodyMedium = baseType.bodyMedium.copy(letterSpacing = 0.sp),
    labelLarge = baseType.labelLarge.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp),
    labelMedium = baseType.labelMedium.copy(fontWeight = FontWeight.Medium, letterSpacing = 0.sp),
)

@Composable
internal fun WatchTheme(dark: Boolean, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (dark) nighttime else daylight,
        typography = watchType,
        shapes = Shapes(
            small = RoundedCornerShape(6.dp),
            medium = RoundedCornerShape(8.dp),
            large = RoundedCornerShape(12.dp),
            extraLarge = RoundedCornerShape(16.dp),
        ),
        content = content,
    )
}

internal enum class Glyph {
    Mark, Back, Forward, Add, Refresh, Account, Table, Clock, Link, Check,
    Row, Rule, Calendar, Filter, Key, Heart, Exit, Pause, Play, Trash, Theme,
}

@Composable
internal fun BrandMark() {
    Surface(Modifier.size(34.dp), color = iconBackground, shape = MaterialTheme.shapes.medium) {
        Box(contentAlignment = Alignment.Center) {
            WatchGlyph(Glyph.Mark, iconForeground)
        }
    }
}

@Composable
internal fun GlyphTile(glyph: Glyph) {
    Surface(Modifier.size(42.dp), color = MaterialTheme.colorScheme.primaryContainer, shape = MaterialTheme.shapes.medium) {
        Box(contentAlignment = Alignment.Center) {
            WatchGlyph(glyph, MaterialTheme.colorScheme.onPrimaryContainer)
        }
    }
}

@Composable
internal fun WatchActionRow(
    title: String,
    glyph: Glyph,
    enabled: Boolean,
    onClick: () -> Unit,
    destructive: Boolean = false,
) {
    val palette = MaterialTheme.colorScheme
    val color = when {
        !enabled -> palette.onSurface.copy(alpha = 0.38f)
        destructive -> palette.error
        else -> palette.primary
    }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        WatchGlyph(glyph, color)
        Text(title, Modifier.weight(1f), color = color, style = MaterialTheme.typography.labelLarge)
        if (!destructive) WatchGlyph(Glyph.Forward, color, Modifier.size(16.dp))
    }
}

@Composable
internal fun WatchGlyph(glyph: Glyph, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.size(22.dp)) {
        scale(size.width / 24f, size.height / 24f, pivot = Offset.Zero) {
            val stroke = Stroke(width = 1.65f, cap = StrokeCap.Round)
            fun line(vararg coords: Float) {
                val path = Path().apply {
                    moveTo(coords[0], coords[1])
                    for (i in 2 until coords.size step 2) lineTo(coords[i], coords[i + 1])
                }
                drawPath(path, color, style = stroke)
            }
            fun dot(x: Float, y: Float, radius: Float = 2f, filled: Boolean = true) {
                drawCircle(color, radius, Offset(x, y), style = if (filled) androidx.compose.ui.graphics.drawscope.Fill else stroke)
            }
            fun frame(top: Float = 4f) {
                drawRoundRect(color, Offset(3f, top), Size(18f, 20f - top), CornerRadius(3f), style = stroke)
            }
            when (glyph) {
                Glyph.Mark -> {
                    frame()
                    line(4f, 15f, 8.5f, 15f, 11.5f, 9f, 15f, 14f, 20f, 10f)
                    dot(15f, 14f, 1.4f)
                }
                Glyph.Theme -> {
                    val crescent = Path().apply {
                        moveTo(11f, 3.5f)
                        cubicTo(4f, 4.5f, 1.5f, 12.5f, 6f, 17.5f)
                        cubicTo(10f, 22f, 18f, 20.5f, 20.5f, 14f)
                        cubicTo(14.5f, 16f, 8.5f, 9.5f, 11f, 3.5f)
                        close()
                    }
                    drawPath(crescent, color, style = stroke)
                }
                Glyph.Back -> {
                    line(11f, 6f, 5f, 12f, 11f, 18f)
                    line(5f, 12f, 19f, 12f)
                }
                Glyph.Forward -> line(10f, 6f, 16f, 12f, 10f, 18f)
                Glyph.Add -> {
                    line(5f, 12f, 19f, 12f)
                    line(12f, 5f, 12f, 19f)
                }
                Glyph.Refresh -> {
                    drawArc(color, 6f, 296f, false, Offset(4.5f, 4.5f), Size(15f, 15f), style = stroke)
                    line(19.5f, 4f, 19.5f, 9f, 15f, 9f)
                }
                Glyph.Account -> {
                    dot(12f, 8f, 3.2f, filled = false)
                    drawArc(color, 180f, 180f, false, Offset(5f, 13f), Size(14f, 12f), style = stroke)
                }
                Glyph.Table -> {
                    frame()
                    line(3.5f, 10f, 20.5f, 10f)
                    line(3.5f, 15f, 20.5f, 15f)
                    line(11f, 10f, 11f, 20f)
                }
                Glyph.Clock -> {
                    dot(12f, 12f, 8f, filled = false)
                    line(12f, 7f, 12f, 12f, 15.5f, 14f)
                }
                Glyph.Link -> {
                    line(13f, 5f, 19f, 5f, 19f, 11f)
                    line(19f, 5f, 10f, 14f)
                    line(8f, 6f, 5f, 6f, 5f, 19f, 18f, 19f, 18f, 16f)
                }
                Glyph.Check -> line(5f, 12f, 10f, 17f, 19f, 7f)
                Glyph.Row -> {
                    frame()
                    line(3.5f, 9.5f, 20.5f, 9.5f)
                    line(3.5f, 15f, 20.5f, 15f)
                    line(8f, 12.25f, 16f, 12.25f)
                }
                Glyph.Calendar -> {
                    frame(6f)
                    line(3.5f, 11f, 20.5f, 11f)
                    line(8f, 4f, 8f, 8f)
                    line(16f, 4f, 16f, 8f)
                    dot(12f, 15.5f, 1.3f)
                }
                Glyph.Rule -> {
                    line(12f, 3.5f, 20.5f, 12f, 12f, 20.5f, 3.5f, 12f, 12f, 3.5f)
                    line(8.5f, 12f, 11f, 14.5f, 15.5f, 10f)
                }
                Glyph.Filter -> {
                    line(4f, 6f, 20f, 6f)
                    line(7f, 12f, 17f, 12f)
                    line(10f, 18f, 14f, 18f)
                }
                Glyph.Key -> {
                    dot(8f, 9f, 4f, filled = false)
                    line(11f, 12f, 19f, 20f)
                    line(14.5f, 15.5f, 17f, 13f)
                    line(17f, 18f, 19.5f, 15.5f)
                }
                Glyph.Heart -> {
                    val heart = Path().apply {
                        moveTo(12f, 20f)
                        cubicTo(8f, 17f, 3f, 14f, 3f, 9.5f)
                        cubicTo(3f, 5f, 8f, 3f, 12f, 7.5f)
                        cubicTo(16f, 3f, 21f, 5f, 21f, 9.5f)
                        cubicTo(21f, 14f, 16f, 17f, 12f, 20f)
                    }
                    drawPath(heart, color, style = stroke)
                }
                Glyph.Exit -> {
                    line(13.5f, 6f, 5f, 6f, 5f, 18f, 13.5f, 18f)
                    line(10f, 12f, 20f, 12f)
                    line(16.5f, 8.5f, 20f, 12f, 16.5f, 15.5f)
                }
                Glyph.Pause -> {
                    line(9f, 6f, 9f, 18f)
                    line(15f, 6f, 15f, 18f)
                }
                Glyph.Play -> line(8f, 5f, 19f, 12f, 8f, 19f, 8f, 5f)
                Glyph.Trash -> {
                    line(4f, 7f, 20f, 7f)
                    line(9f, 7f, 9f, 4f, 15f, 4f, 15f, 7f)
                    line(6.5f, 7f, 8f, 20f, 16f, 20f, 17.5f, 7f)
                }
            }
        }
    }
}
