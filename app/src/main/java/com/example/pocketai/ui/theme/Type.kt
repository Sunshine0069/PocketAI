package com.example.pocketai.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

private fun type(size: Int, height: Int, weight: FontWeight = FontWeight.Normal) = TextStyle(
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = height.sp,
    letterSpacing = 0.sp,
)

val Typography = Typography(
    displayLarge = type(56, 68, FontWeight.SemiBold),
    displayMedium = type(44, 56, FontWeight.SemiBold),
    displaySmall = type(36, 46, FontWeight.SemiBold),
    headlineLarge = type(32, 42, FontWeight.SemiBold),
    headlineMedium = type(28, 38, FontWeight.SemiBold),
    headlineSmall = type(24, 34, FontWeight.SemiBold),
    titleLarge = type(22, 30, FontWeight.SemiBold),
    titleMedium = type(17, 26, FontWeight.SemiBold),
    titleSmall = type(15, 22, FontWeight.SemiBold),
    bodyLarge = type(16, 26),
    bodyMedium = type(14, 23),
    bodySmall = type(13, 20),
    labelLarge = type(14, 20, FontWeight.Medium),
    labelMedium = type(12, 18, FontWeight.Medium),
    labelSmall = type(12, 17, FontWeight.Medium),
)
