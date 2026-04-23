package com.kozudigital.tilia.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import com.kozudigital.tilia.R

/**
 * Paion typography — copied 1:1 from Project Subzero's type system
 * (Google Sans Flex 400/600 + Roboto Flex logo font, stylistic-set
 * features ss02 + dlig enabled globally for character variants).
 */
object AppFonts {
    val googleFlex400 = FontFamily(Font(R.font.google_sans_flex_400))
    val googleFlex600 = FontFamily(Font(R.font.google_sans_flex_600))
    val robotoFlexTopBar = FontFamily(Font(R.font.roboto_flex_logo))
}

private val BaseTypography = Typography()

val PaionTypography: Typography = Typography(
    displayLarge = BaseTypography.displayLarge.copy(
        fontFamily = AppFonts.googleFlex600,
        fontFeatureSettings = "ss02, dlig"
    ),
    displayMedium = BaseTypography.displayMedium.copy(
        fontFamily = AppFonts.googleFlex600,
        fontFeatureSettings = "ss02, dlig"
    ),
    displaySmall = BaseTypography.displaySmall.copy(
        fontFamily = AppFonts.googleFlex600,
        fontFeatureSettings = "ss02, dlig"
    ),
    headlineLarge = BaseTypography.headlineLarge.copy(
        fontFamily = AppFonts.googleFlex600,
        fontFeatureSettings = "ss02, dlig"
    ),
    headlineMedium = BaseTypography.headlineMedium.copy(
        fontFamily = AppFonts.googleFlex600,
        fontFeatureSettings = "ss02, dlig"
    ),
    headlineSmall = BaseTypography.headlineSmall.copy(
        fontFamily = AppFonts.googleFlex600,
        fontFeatureSettings = "ss02, dlig"
    ),
    titleLarge = BaseTypography.titleLarge.copy(
        fontFamily = AppFonts.googleFlex400,
        fontFeatureSettings = "ss02, dlig"
    ),
    titleMedium = BaseTypography.titleMedium.copy(
        fontFamily = AppFonts.googleFlex600,
        fontFeatureSettings = "ss02, dlig"
    ),
    titleSmall = BaseTypography.titleSmall.copy(
        fontFamily = AppFonts.googleFlex600,
        fontFeatureSettings = "ss02, dlig"
    ),
    bodyLarge = BaseTypography.bodyLarge.copy(
        fontFamily = AppFonts.googleFlex600,
        fontFeatureSettings = "ss02, dlig"
    ),
    bodyMedium = BaseTypography.bodyMedium.copy(
        fontFamily = AppFonts.googleFlex400,
        fontFeatureSettings = "ss02, dlig"
    ),
    bodySmall = BaseTypography.bodySmall.copy(
        fontFamily = AppFonts.googleFlex400,
        fontFeatureSettings = "ss02, dlig"
    ),
    labelLarge = BaseTypography.labelLarge.copy(
        fontFamily = AppFonts.googleFlex600,
        fontFeatureSettings = "ss02, dlig"
    ),
    labelMedium = BaseTypography.labelMedium.copy(
        fontFamily = AppFonts.googleFlex600,
        fontFeatureSettings = "ss02, dlig"
    ),
    labelSmall = BaseTypography.labelSmall.copy(
        fontFamily = AppFonts.googleFlex600,
        fontFeatureSettings = "ss02, dlig"
    )
)
