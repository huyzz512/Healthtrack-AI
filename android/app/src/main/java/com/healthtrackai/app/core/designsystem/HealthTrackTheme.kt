package com.healthtrackai.app.core.designsystem

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import com.healthtrackai.app.ui.theme.HealthPalette

@Composable
fun HealthTrackTheme(
    darkTheme: Boolean = false,
    content: @Composable () -> Unit,
) {
    val background by animateColorAsState(
        targetValue = if (darkTheme) HealthPalette.ThemeBackgroundDark else HealthPalette.ThemeBackgroundLight,
        animationSpec = tween(280, easing = FastOutSlowInEasing),
        label = "theme-background",
    )
    val surface by animateColorAsState(
        targetValue = if (darkTheme) HealthPalette.ThemeSurfaceDark else Color.White,
        animationSpec = tween(280, easing = FastOutSlowInEasing),
        label = "theme-surface",
    )
    val surfaceVariant by animateColorAsState(
        targetValue = if (darkTheme) HealthPalette.ThemeSurfaceVariantDark else HealthPalette.ThemeSurfaceVariantLight,
        animationSpec = tween(280, easing = FastOutSlowInEasing),
        label = "theme-surface-variant",
    )
    val primary by animateColorAsState(
        targetValue = if (darkTheme) HealthPalette.ThemePrimaryDark else HealthPalette.ThemePrimaryLight,
        animationSpec = tween(280, easing = FastOutSlowInEasing),
        label = "theme-primary",
    )
    val onPrimary by animateColorAsState(
        targetValue = if (darkTheme) HealthPalette.ThemeOnPrimaryDark else Color.White,
        animationSpec = tween(280, easing = FastOutSlowInEasing),
        label = "theme-on-primary",
    )
    val onSurface by animateColorAsState(
        targetValue = if (darkTheme) HealthPalette.ThemeOnSurfaceDark else HealthPalette.ThemeOnSurfaceLight,
        animationSpec = tween(280, easing = FastOutSlowInEasing),
        label = "theme-on-surface",
    )
    val onSurfaceVariant by animateColorAsState(
        targetValue = if (darkTheme) HealthPalette.ThemeOnSurfaceVariantDark else HealthPalette.ThemeOnSurfaceVariantLight,
        animationSpec = tween(280, easing = FastOutSlowInEasing),
        label = "theme-on-surface-variant",
    )
    val outline by animateColorAsState(
        targetValue = if (darkTheme) HealthPalette.ThemeOutlineDark else HealthPalette.ThemeOutlineLight,
        animationSpec = tween(280, easing = FastOutSlowInEasing),
        label = "theme-outline",
    )
    val outlineVariant by animateColorAsState(
        targetValue = if (darkTheme) HealthPalette.ThemeOutlineVariantDark else HealthPalette.ThemeOutlineVariantLight,
        animationSpec = tween(280, easing = FastOutSlowInEasing),
        label = "theme-outline-variant",
    )
    val colorScheme = if (darkTheme) {
        darkColorScheme(
            primary = primary,
            onPrimary = onPrimary,
            secondary = primary,
            onSecondary = onPrimary,
            tertiary = HealthPalette.ThemeTertiaryDark,
            onTertiary = HealthPalette.ThemeOnTertiaryDark,
            tertiaryContainer = HealthPalette.ThemeTertiaryContainerDark,
            onTertiaryContainer = HealthPalette.ThemeOnTertiaryContainerDark,
            primaryContainer = HealthPalette.ThemePrimaryContainerDark,
            onPrimaryContainer = HealthPalette.ThemeOnPrimaryContainerDark,
            secondaryContainer = HealthPalette.ThemeSecondaryContainerDark,
            onSecondaryContainer = HealthPalette.ThemeOnPrimaryContainerDark,
            error = HealthPalette.ThemeErrorDark,
            onError = HealthPalette.ThemeOnErrorDark,
            errorContainer = HealthPalette.ThemeErrorContainerDark,
            onErrorContainer = HealthPalette.ThemeOnErrorContainerDark,
            background = background,
            onBackground = onSurface,
            surface = surface,
            onSurface = onSurface,
            surfaceVariant = surfaceVariant,
            onSurfaceVariant = onSurfaceVariant,
            surfaceContainerLow = HealthPalette.ThemeSurfaceContainerLowDark,
            surfaceContainer = HealthPalette.ThemeSurfaceContainerDark,
            surfaceContainerHigh = HealthPalette.ThemeSurfaceContainerHighDark,
            outline = outline,
            outlineVariant = outlineVariant,
        )
    } else {
        lightColorScheme(
            primary = primary,
            onPrimary = onPrimary,
            secondary = primary,
            onSecondary = onPrimary,
            tertiary = HealthPalette.ThemeTertiaryLight,
            onTertiary = HealthPalette.ThemeOnTertiaryLight,
            tertiaryContainer = HealthPalette.ThemeTertiaryContainerLight,
            onTertiaryContainer = HealthPalette.ThemeOnTertiaryContainerLight,
            primaryContainer = HealthPalette.ThemePrimaryContainerLight,
            onPrimaryContainer = HealthPalette.ThemeOnPrimaryContainerLight,
            secondaryContainer = HealthPalette.ThemeSecondaryContainerLight,
            onSecondaryContainer = HealthPalette.ThemeOnSecondaryContainerLight,
            error = HealthPalette.ThemeErrorLight,
            onError = HealthPalette.ThemeOnErrorLight,
            errorContainer = HealthPalette.ThemeErrorContainerLight,
            onErrorContainer = HealthPalette.ThemeOnErrorContainerLight,
            surfaceVariant = surfaceVariant,
            onSurfaceVariant = onSurfaceVariant,
            surfaceContainerLow = HealthPalette.ThemeSurfaceContainerLowLight,
            surfaceContainer = HealthPalette.ThemeSurfaceContainerLight,
            surfaceContainerHigh = HealthPalette.ThemeSurfaceContainerHighLight,
            outline = outline,
            outlineVariant = outlineVariant,
            background = background,
            onBackground = onSurface,
            surface = surface,
            onSurface = onSurface,
        )
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = HealthTypography,
        content = content,
    )
}
