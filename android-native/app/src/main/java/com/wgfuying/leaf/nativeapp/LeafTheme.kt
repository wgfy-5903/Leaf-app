package com.wgfuying.leaf.nativeapp

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.sp

object LeafColors {
    val Paper = Color(0xFFF5F3EE)
    val PaperSoft = Color(0xFFE9E5DC)
    val Card = Color(0xFFFCFBF8)
    val Ink = Color(0xFF302C24)
    val Muted = Color(0xFF8B887F)
    val Cyan = Color(0xFF2F9E9E)
    val CyanSoft = Color(0xFFE2F1F1)
    val Line = Color(0xFFDDD8CD)
    val Danger = Color(0xFFC0392B)
}

private val Serif = FontFamily.Serif

private val LeafTypography = Typography(
    headlineSmall = TextStyle(fontFamily = Serif, fontSize = 22.sp, color = LeafColors.Ink),
    titleLarge = TextStyle(fontFamily = Serif, fontSize = 19.sp, color = LeafColors.Ink),
    titleMedium = TextStyle(fontFamily = Serif, fontSize = 16.sp, color = LeafColors.Ink),
    titleSmall = TextStyle(fontFamily = Serif, fontSize = 14.sp, color = LeafColors.Ink),
    bodyLarge = TextStyle(fontFamily = Serif, fontSize = 15.sp, color = LeafColors.Ink, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontFamily = Serif, fontSize = 14.sp, color = LeafColors.Ink, lineHeight = 22.sp),
    bodySmall = TextStyle(fontFamily = Serif, fontSize = 12.sp, color = LeafColors.Muted),
    labelSmall = TextStyle(fontFamily = Serif, fontSize = 11.sp, color = LeafColors.Muted)
)

@Composable
fun LeafTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = LeafColors.Cyan,
            onPrimary = Color.White,
            secondary = LeafColors.Cyan,
            background = LeafColors.Paper,
            onBackground = LeafColors.Ink,
            surface = LeafColors.Card,
            onSurface = LeafColors.Ink,
            outline = LeafColors.Line,
            error = LeafColors.Danger
        ),
        typography = LeafTypography,
        content = content
    )
}
