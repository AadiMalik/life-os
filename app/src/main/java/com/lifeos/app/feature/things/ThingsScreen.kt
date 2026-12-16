package com.lifeos.app.feature.things

import com.lifeos.app.R

import androidx.compose.ui.res.stringResource

import androidx.annotation.StringRes

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifeos.app.core.theme.LifeColors
import com.lifeos.app.core.theme.Sora
import com.lifeos.app.core.ui.GlassCard
import com.lifeos.app.core.ui.SectionLabel

@Composable
fun ThingsScreen() = ComingSoon(
    R.string.my_things,
    listOf(
        R.string.assets to R.string.assets_body,
        R.string.bills to R.string.bills_body,
        R.string.documents to R.string.documents_body,
    ),
)

@Composable
fun ScanScreen() = ComingSoon(
    R.string.smart_scan,
    listOf(
        R.string.bills to R.string.scan_bills,
        R.string.prescriptions to R.string.scan_prescriptions,
        R.string.documents to R.string.scan_documents,
    ),
)

@Composable
private fun ComingSoon(@StringRes title: Int, items: List<Pair<Int, Int>>) {
    Column(Modifier.fillMaxSize().statusBarsPadding().padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(stringResource(title), color = LifeColors.Text, fontFamily = Sora, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        items.forEach { (h, d) ->
            GlassCard {
                SectionLabel(stringResource(h))
                Text(stringResource(d), color = LifeColors.TextMuted, fontSize = 13.sp)
            }
        }
    }
}
