package com.healthtrackai.app.core.designsystem

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.Font
import com.healthtrackai.app.R
import androidx.compose.ui.unit.sp

private fun healthText(size: Int, line: Int, weight: FontWeight = FontWeight.Normal) = TextStyle(
    fontFamily = FontFamily(Font(R.font.inter)), fontWeight = weight, fontSize = size.sp,
    lineHeight = line.sp, fontFeatureSettings = "tnum",
)

val HealthTypography = Typography(
    displayLarge = healthText(48, 56), displayMedium = healthText(40, 48), displaySmall = healthText(36, 44),
    headlineLarge = healthText(32, 40, FontWeight.Bold), headlineMedium = healthText(28, 36, FontWeight.Bold), headlineSmall = healthText(24, 32, FontWeight.SemiBold),
    titleLarge = healthText(22, 30, FontWeight.SemiBold), titleMedium = healthText(16, 24, FontWeight.SemiBold), titleSmall = healthText(14, 20, FontWeight.SemiBold),
    bodyLarge = healthText(16, 24), bodyMedium = healthText(14, 22), bodySmall = healthText(12, 18),
    labelLarge = healthText(14, 20, FontWeight.Medium), labelMedium = healthText(12, 18, FontWeight.Medium), labelSmall = healthText(11, 16, FontWeight.Medium),
)
