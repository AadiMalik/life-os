package com.lifeos.app.core.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import kotlin.math.floor

/**
 * The largest font size (at most [max], at least [min]) at which every one of [labels] fits on
 * one line in [width]. Used for rows of tabs and tiles so all labels share one size, even with
 * the phone's large-text setting ("Prescription", "Documents", "Calendar" stay whole).
 */
@Composable
fun fittingFontSize(labels: List<String>, width: Dp, style: TextStyle, max: TextUnit, min: TextUnit = 9.sp): TextUnit {
    val measurer = rememberTextMeasurer()
    val style = androidx.compose.material3.LocalTextStyle.current.merge(style)
    val density = LocalDensity.current
    val widest = labels.maxOfOrNull { measurer.measure(it, style.copy(fontSize = max), maxLines = 1, softWrap = false).size.width } ?: return max
    val room = with(density) { width.toPx() }
    if (widest <= room || widest == 0) return max
    val scaled = floor(max.value * room / widest * 2f) / 2f // in half-sp steps
    return scaled.coerceAtLeast(min.value).sp
}
