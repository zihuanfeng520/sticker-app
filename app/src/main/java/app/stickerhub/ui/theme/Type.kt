package app.stickerhub.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Typography scale following Spec Section 8.1.C and Apple HIG readability principles:
 * - System default font (no embedded custom CJK font)
 * - In dark mode, heading weights automatically drop by one step (Bold -> SemiBold, SemiBold -> Medium)
 *   to avoid halation on dark surfaces while keeping CJK body text at Normal.
 * - Line height 1.5x for CJK legibility; body >= 14sp, secondary >= 12sp.
 */
fun appTypography(isDark: Boolean): Typography {
    val strongHeadingWeight = if (isDark) FontWeight.SemiBold else FontWeight.Bold
    val mediumHeadingWeight = if (isDark) FontWeight.Medium else FontWeight.SemiBold
    val bodyWeight = FontWeight.Normal

    return Typography(
        headlineMedium = TextStyle(
            fontFamily = FontFamily.Default,
            fontWeight = strongHeadingWeight,
            fontSize = 24.sp,
            lineHeight = 34.sp,
            letterSpacing = (-0.3).sp
        ),
        headlineSmall = TextStyle(
            fontFamily = FontFamily.Default,
            fontWeight = strongHeadingWeight,
            fontSize = 20.sp,
            lineHeight = 30.sp,
            letterSpacing = (-0.2).sp
        ),
        titleLarge = TextStyle(
            fontFamily = FontFamily.Default,
            fontWeight = mediumHeadingWeight,
            fontSize = 18.sp,
            lineHeight = 27.sp,
            letterSpacing = (-0.1).sp
        ),
        titleMedium = TextStyle(
            fontFamily = FontFamily.Default,
            fontWeight = mediumHeadingWeight,
            fontSize = 16.sp,
            lineHeight = 24.sp
        ),
        titleSmall = TextStyle(
            fontFamily = FontFamily.Default,
            fontWeight = mediumHeadingWeight,
            fontSize = 14.sp,
            lineHeight = 21.sp
        ),
        bodyLarge = TextStyle(
            fontFamily = FontFamily.Default,
            fontWeight = bodyWeight,
            fontSize = 16.sp,
            lineHeight = 25.sp
        ),
        bodyMedium = TextStyle(
            fontFamily = FontFamily.Default,
            fontWeight = bodyWeight,
            fontSize = 14.sp,
            lineHeight = 22.sp
        ),
        bodySmall = TextStyle(
            fontFamily = FontFamily.Default,
            fontWeight = bodyWeight,
            fontSize = 12.sp,
            lineHeight = 18.sp
        ),
        labelLarge = TextStyle(
            fontFamily = FontFamily.Default,
            fontWeight = mediumHeadingWeight,
            fontSize = 14.sp,
            lineHeight = 20.sp
        ),
        labelMedium = TextStyle(
            fontFamily = FontFamily.Default,
            fontWeight = mediumHeadingWeight,
            fontSize = 12.sp,
            lineHeight = 16.sp
        ),
        labelSmall = TextStyle(
            fontFamily = FontFamily.Default,
            fontWeight = mediumHeadingWeight,
            fontSize = 12.sp,
            lineHeight = 16.sp
        )
    )
}

/** Applies tabular numerals ("tnum") for dynamic counters, progress, timestamps, and sizes. */
fun TextStyle.tabularNums(): TextStyle = copy(fontFeatureSettings = "tnum")
