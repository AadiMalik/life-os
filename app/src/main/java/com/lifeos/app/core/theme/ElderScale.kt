package com.lifeos.app.core.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import com.lifeos.app.domain.DisplaySettings

/** Elder mode: makes all text in [content] bigger, on top of the phone's own text size. */
@Composable
fun ElderScale(enabled: Boolean, content: @Composable () -> Unit) {
    val d = LocalDensity.current
    CompositionLocalProvider(
        LocalDensity provides Density(d.density, DisplaySettings.fontScale(d.fontScale, enabled)),
        content = content,
    )
}
