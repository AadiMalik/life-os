package com.lifeos.app.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifeos.app.core.theme.LifeColors
import com.lifeos.app.core.theme.LocalProfession
import com.lifeos.app.core.theme.Profession

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    strong: Boolean = false,
    radius: Dp = 22.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(radius)
    var m = modifier
        .fillMaxWidth()
        .clip(shape)
        .glassFill(LocalProfession.current, strong)
        .border(1.dp, LifeColors.GlassBorder, shape)
    if (onClick != null) m = m.clickable(onClick = onClick)
    Column(m.padding(14.dp), content = content)
}

/**
 * Glass fill that keeps text readable: a dark layer in the profession's base colour hides
 * the background motifs, and a faint white sheen on top keeps the glass look.
 */
fun Modifier.glassFill(profession: Profession, strong: Boolean = false): Modifier = this
    .background(profession.base.copy(alpha = if (strong) 0.9f else 0.76f))
    .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.075f), Color.White.copy(alpha = 0.03f))))

/** The glowing AI orb used for the assistant button and hero. */
@Composable
fun GlowOrb(profession: Profession, size: Dp, modifier: Modifier = Modifier, content: @Composable () -> Unit = {}) {
    Box(
        modifier
            .shadow(size / 3, CircleShape, ambientColor = profession.accent, spotColor = profession.accent)
            .size(size)
            .clip(CircleShape)
            .background(
                Brush.radialGradient(
                    0f to Color.White,
                    0.38f to profession.accent,
                    1f to profession.accent2,
                ),
            ),
        contentAlignment = androidx.compose.ui.Alignment.Center,
    ) { content() }
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(),
        modifier = modifier,
        color = LifeColors.TextMuted,
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 1.sp,
    )
}
