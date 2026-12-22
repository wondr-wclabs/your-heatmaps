package com.example.yourheatmaps.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.example.yourheatmaps.R

val NType82 = FontFamily(Font(R.font.ntype82_regular, weight = FontWeight.Normal))

private fun uiStyle(size: Int, lineHeight: Int, weight: FontWeight = FontWeight.Normal) =
  TextStyle(
    fontFamily = FontFamily.SansSerif,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = lineHeight.sp,
  )

val Typography =
  Typography(
    displayLarge = uiStyle(48, 54, FontWeight.Medium),
    displayMedium = uiStyle(40, 46, FontWeight.Medium),
    displaySmall = uiStyle(36, 44, FontWeight.Medium).copy(fontFeatureSettings = "tnum"),
    headlineLarge = uiStyle(30, 36, FontWeight.SemiBold),
    headlineMedium = uiStyle(28, 36, FontWeight.SemiBold),
    headlineSmall = uiStyle(22, 28, FontWeight.SemiBold),
    titleLarge = uiStyle(20, 26, FontWeight.SemiBold),
    titleMedium = uiStyle(16, 22, FontWeight.SemiBold),
    titleSmall = uiStyle(14, 20, FontWeight.SemiBold),
    bodyLarge = uiStyle(16, 24),
    bodyMedium = uiStyle(14, 21),
    bodySmall = uiStyle(12, 18),
    labelLarge = uiStyle(14, 20, FontWeight.SemiBold),
    labelMedium = uiStyle(12, 18, FontWeight.Medium),
    labelSmall = uiStyle(10, 15, FontWeight.Medium),
  )
