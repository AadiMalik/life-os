package com.lifeos.app.feature.things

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
    "My things",
    listOf(
        "Assets" to "Car, house, gold, electronics — with documents and warranty.",
        "Bills" to "Electricity, gas, internet — due-date alerts.",
        "Documents" to "CNIC, passport, licence, insurance — expiry alerts.",
    ),
)

@Composable
fun ScanScreen() = ComingSoon(
    "Smart scan",
    listOf(
        "Bills" to "Reads amount, reference and due date.",
        "Prescriptions" to "Reads medicines; you confirm before anything is saved.",
        "Documents" to "Reads numbers and expiry dates, in Urdu and English.",
    ),
)

@Composable
private fun ComingSoon(title: String, items: List<Pair<String, String>>) {
    Column(Modifier.fillMaxSize().statusBarsPadding().padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(title, color = LifeColors.Text, fontFamily = Sora, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        items.forEach { (h, d) ->
            GlassCard {
                SectionLabel(h)
                Text(d, color = LifeColors.TextMuted, fontSize = 13.sp)
            }
        }
    }
}
