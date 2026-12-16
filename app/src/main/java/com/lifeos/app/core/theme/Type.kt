package com.lifeos.app.core.theme

import androidx.compose.ui.text.style.TextDirection

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.lifeos.app.R

/** Body text. Bundled so the app looks the same on every phone and works offline. */
val Inter = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold),
)

/** Headings, names and big numbers. */
val Sora = FontFamily(
    Font(R.font.sora_semibold, FontWeight.SemiBold),
    Font(R.font.sora_bold, FontWeight.Bold),
    Font(R.font.sora_extrabold, FontWeight.ExtraBold),
)

/** Clock times ("2:00 PM") always read left to right, also in Urdu. */
val TimeText = TextStyle(fontFamily = Inter, textDirection = TextDirection.Ltr)

/** Text fields do not read the theme's text style, so they start from this. */
val FieldText = TextStyle(fontFamily = Inter, color = LifeColors.Text)

val LifeTypography: Typography = Typography().run {
    fun TextStyle.inter() = copy(fontFamily = Inter)
    fun TextStyle.sora() = copy(fontFamily = Sora, fontWeight = FontWeight.Bold)
    Typography(
        displayLarge = displayLarge.sora(), displayMedium = displayMedium.sora(), displaySmall = displaySmall.sora(),
        headlineLarge = headlineLarge.sora(), headlineMedium = headlineMedium.sora(), headlineSmall = headlineSmall.sora(),
        titleLarge = titleLarge.sora(), titleMedium = titleMedium.inter(), titleSmall = titleSmall.inter(),
        bodyLarge = bodyLarge.inter(), bodyMedium = bodyMedium.inter(), bodySmall = bodySmall.inter(),
        labelLarge = labelLarge.inter(), labelMedium = labelMedium.inter(), labelSmall = labelSmall.inter(),
    )
}
