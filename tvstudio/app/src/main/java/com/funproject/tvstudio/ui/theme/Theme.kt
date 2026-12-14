package com.funproject.tvstudio.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

/**
 * "Control room after hours": warm near-black, cream type, one ember accent for anything you can touch,
 * teal for live/verified state, amber for experimental, rose for errors.
 */
object Palette {
    val Ink = Color(0xFF0E0F12)
    val Surface = Color(0xFF15171C)
    val Raised = Color(0xFF1D2027)
    val Lift = Color(0xFF262A33)
    val Line = Color(0xFF2C313B)
    val Cream = Color(0xFFF2EDE4)
    val Muted = Color(0xFF9C978E)
    val Faint = Color(0xFF615D57)
    val Ember = Color(0xFFFF7A45)
    val EmberDeep = Color(0xFFC4511F)
    val Teal = Color(0xFF4FD1C5)
    val Amber = Color(0xFFF5B942)
    val Rose = Color(0xFFFF5C7A)
}

object Type {
    val display = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Black, fontSize = 34.sp, letterSpacing = (-0.03).em, lineHeight = 36.sp, color = Palette.Cream)
    val title = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 19.sp, letterSpacing = (-0.01).em, color = Palette.Cream)
    val label = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = Palette.Cream)
    val body = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp, color = Palette.Muted)
    val caption = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 11.sp, letterSpacing = 0.08.em, color = Palette.Faint)
    val mono = TextStyle(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Medium, fontSize = 13.sp, color = Palette.Cream)
    val monoBig = TextStyle(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 22.sp, color = Palette.Cream)
}

@Composable
fun TvStudioTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Palette.Ember, onPrimary = Palette.Ink,
            secondary = Palette.Teal, onSecondary = Palette.Ink,
            tertiary = Palette.Amber,
            background = Palette.Ink, onBackground = Palette.Cream,
            surface = Palette.Surface, onSurface = Palette.Cream,
            surfaceVariant = Palette.Raised, onSurfaceVariant = Palette.Muted,
            surfaceContainer = Palette.Raised, surfaceContainerHigh = Palette.Lift, surfaceContainerLow = Palette.Surface,
            outline = Palette.Line, outlineVariant = Palette.Line,
            error = Palette.Rose, onError = Palette.Ink,
        ),
        content = content,
    )
}
