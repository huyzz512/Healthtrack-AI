package com.healthtrackai.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

object HealthPalette {
    private val activityBackgroundLight = Color(0xFFFFF1F2)
    private val activityBackgroundDark = Color(0xFF3B1020)
    private val activityAccentLight = Color(0xFFE11D48)
    private val activityAccentDark = Color(0xFFFB7185)
    private val moodBackgroundLight = Color(0xFFECFDF5)
    private val moodBackgroundDark = Color(0xFF103227)
    private val moodAccentLight = Color(0xFF059669)
    private val moodAccentDark = Color(0xFF34D399)
    private val nutritionBackgroundLight = Color(0xFFEFF6FF)
    private val nutritionBackgroundDark = Color(0xFF112742)
    private val nutritionAccentLight = Color(0xFF2563EB)
    private val nutritionAccentDark = Color(0xFF60A5FA)
    private val sleepBackgroundLight = Color(0xFFF5F3FF)
    private val sleepBackgroundDark = Color(0xFF24193B)
    private val sleepAccentLight = Color(0xFF7C3AED)
    private val sleepAccentDark = Color(0xFFA78BFA)
    private val warningLight = Color(0xFFB45309)
    private val warningContainerLight = Color(0xFFFFF7ED)
    private val warningDark = Color(0xFFF59E0B)
    private val warningContainerDark = Color(0xFF422006)
    private val primaryDark = Color(0xFF5EEAD4)
    private val primaryLight = Color(0xFF0F766E)
    private val primaryContainerLight = Color(0xFFCCFBF1)
    private val primaryContainerDark = Color(0xFF134E4A)
    private val secondaryContainerLight = Color(0xFFECFDF5)
    private val secondaryContainerDark = Color(0xFF12352F)
    private val onPrimaryContainerLight = Color(0xFF134E4A)
    private val onPrimaryContainerDark = Color(0xFFCCFBF1)
    private val onSecondaryContainerLight = Color(0xFF065F46)
    private val nutritionTrackLight = Color(0xFFDBEAFE)
    private val nutritionTrackDark = Color(0xFF1E3A5F)
    private val backgroundLight = Color(0xFFF7F9FC)
    private val backgroundDark = Color(0xFF0B1120)
    private val surfaceDark = Color(0xFF111B2E)
    private val surfaceVariantLight = Color(0xFFEFF4F8)
    private val surfaceVariantDark = Color(0xFF1E293B)
    private val onPrimaryDark = Color(0xFF042F2E)
    private val onSurfaceLight = Color(0xFF0F172A)
    private val onSurfaceDark = Color(0xFFE2E8F0)
    private val onSurfaceVariantLight = Color(0xFF64748B)
    private val onSurfaceVariantDark = Color(0xFF94A3B8)
    private val outlineLight = Color(0xFF84958B)
    private val outlineDark = Color(0xFF475569)
    private val outlineVariantLight = Color(0xFFD4DED7)
    private val outlineVariantDark = Color(0xFF334155)

    val Background: Color
        @Composable get() = MaterialTheme.colorScheme.background
    val Card: Color
        @Composable get() = MaterialTheme.colorScheme.surface
    val Border: Color
        @Composable get() = MaterialTheme.colorScheme.outlineVariant
    val Primary: Color
        @Composable get() = MaterialTheme.colorScheme.primary
    val Mint: Color
        @Composable get() = MaterialTheme.colorScheme.primaryContainer
    val TextPrimary: Color
        @Composable get() = MaterialTheme.colorScheme.onSurface
    val TextSecondary: Color
        @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant
    val Divider: Color
        @Composable get() = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .45f)
    private val dark: Boolean
        @Composable get() = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val ActivityBackground: Color @Composable get() = if (dark) activityBackgroundDark else activityBackgroundLight
    val ActivityAccent: Color @Composable get() = if (dark) activityAccentDark else activityAccentLight
    val MoodBackground: Color @Composable get() = if (dark) moodBackgroundDark else moodBackgroundLight
    val MoodAccent: Color @Composable get() = if (dark) moodAccentDark else moodAccentLight
    val NutritionBackground: Color @Composable get() = if (dark) nutritionBackgroundDark else nutritionBackgroundLight
    val NutritionAccent: Color @Composable get() = if (dark) nutritionAccentDark else nutritionAccentLight
    val SleepBackground: Color @Composable get() = if (dark) sleepBackgroundDark else sleepBackgroundLight
    val SleepAccent: Color @Composable get() = if (dark) sleepAccentDark else sleepAccentLight
    val Warning: Color @Composable get() = if (dark) warningDark else warningLight
    val WarningContainer: Color @Composable get() = if (dark) warningContainerDark else warningContainerLight
    val ThemePrimaryDark: Color get() = primaryDark
    val ThemePrimaryLight: Color get() = primaryLight
    val ThemeBackgroundLight: Color get() = backgroundLight
    val ThemeBackgroundDark: Color get() = backgroundDark
    val ThemeSurfaceDark: Color get() = surfaceDark
    val ThemeSurfaceVariantLight: Color get() = surfaceVariantLight
    val ThemeSurfaceVariantDark: Color get() = surfaceVariantDark
    val ThemeOnPrimaryDark: Color get() = onPrimaryDark
    val ThemeOnSurfaceLight: Color get() = onSurfaceLight
    val ThemeOnSurfaceDark: Color get() = onSurfaceDark
    val ThemeOnSurfaceVariantLight: Color get() = onSurfaceVariantLight
    val ThemeOnSurfaceVariantDark: Color get() = onSurfaceVariantDark
    val ThemeOutlineLight: Color get() = outlineLight
    val ThemeOutlineDark: Color get() = outlineDark
    val ThemeOutlineVariantLight: Color get() = outlineVariantLight
    val ThemeOutlineVariantDark: Color get() = outlineVariantDark
    val ThemePrimaryContainerLight: Color get() = primaryContainerLight
    val ThemePrimaryContainerDark: Color get() = primaryContainerDark
    val ThemeSecondaryContainerLight: Color get() = secondaryContainerLight
    val ThemeSecondaryContainerDark: Color get() = secondaryContainerDark
    val ThemeOnPrimaryContainerLight: Color get() = onPrimaryContainerLight
    val ThemeOnPrimaryContainerDark: Color get() = onPrimaryContainerDark
    val ThemeOnSecondaryContainerLight: Color get() = onSecondaryContainerLight
    val NutritionTrack: Color @Composable get() = if (dark) nutritionTrackDark else nutritionTrackLight
}
