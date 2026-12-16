package com.lifeos.app.feature.things

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lifeos.app.AppContainer
import com.lifeos.app.R
import com.lifeos.app.core.theme.LifeColors
import com.lifeos.app.core.theme.LocalProfession
import com.lifeos.app.core.theme.Sora
import com.lifeos.app.core.ui.GlassCard
import com.lifeos.app.core.ui.SectionLabel
import com.lifeos.app.data.db.Asset
import com.lifeos.app.data.reminders.due
import com.lifeos.app.domain.AssetKind
import com.lifeos.app.domain.Bills
import com.lifeos.app.domain.Money
import com.lifeos.app.domain.Rupees
import com.lifeos.app.domain.Things
import com.lifeos.app.domain.WorthSummary
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate

data class WorthState(val summary: WorthSummary, val top: List<Asset>, val unvalued: List<Asset>)

class WorthViewModel(container: AppContainer) : ViewModel() {
    val state: StateFlow<WorthState?> = combine(container.database.assetDao().observeAll(), container.database.billDao().observeUnpaid()) { assets, bills ->
        val today = LocalDate.now()
        WorthState(
            Things.summary(assets.map { AssetKind.fromName(it.kind) to it.value }, bills.map { Bills.payable(it.amount, it.amountAfterDue, it.due(), today) }),
            assets.filter { (it.value ?: 0) > 0 }.sortedByDescending { it.value }.take(5),
            assets.filter { (it.value ?: 0) == 0L },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

/** Everything the family owns, by kind; what is owed on bills now; and worth after paying them. */
@Composable
fun WorthScreen(container: AppContainer, onBack: () -> Unit, onOpenAsset: (Long) -> Unit, onOpenBills: () -> Unit) {
    val vm: WorthViewModel = viewModel { WorthViewModel(container) }
    val st by vm.state.collectAsStateWithLifecycle()
    val p = LocalProfession.current
    Column(
        Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Header(stringResource(R.string.total_worth), onBack)
        val s = st?.summary ?: return@Column
        GlassCard(strong = true) {
            Text(stringResource(R.string.worth_assets), color = LifeColors.TextMuted, fontSize = 12.sp)
            Text(Rupees.short(s.total), color = LifeColors.Text, fontFamily = Sora, fontSize = 30.sp, fontWeight = FontWeight.Bold)
            Text(Rupees.full(s.total), color = LifeColors.TextMuted, fontSize = 12.sp)
            if (s.owed > 0) {
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(onClick = onOpenBills).padding(vertical = 4.dp)) {
                    Text(stringResource(R.string.worth_owed), color = LifeColors.TextMuted, fontSize = 13.sp, modifier = Modifier.weight(1f))
                    Text("− " + Rupees.full(s.owed), color = Color(0xFFFCD34D), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Text(stringResource(R.string.worth_net), color = LifeColors.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Text(Rupees.short(s.net), color = LifeColors.Text, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        if (s.kinds.isEmpty()) {
            GlassCard { Text(stringResource(R.string.assets_empty), color = LifeColors.TextMuted, fontSize = 13.sp, lineHeight = 18.sp) }
            return@Column
        }
        GlassCard {
            SectionLabel(stringResource(R.string.worth_by_kind))
            s.kinds.forEach { k ->
                Column(Modifier.padding(vertical = 5.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val (bg, fg) = tagColors(k.kind)
                        Box(Modifier.width(44.dp).height(22.dp).clip(RoundedCornerShape(7.dp)).background(bg), contentAlignment = Alignment.Center) {
                            Text(k.kind.tag, color = fg, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                        }
                        Spacer(Modifier.width(10.dp))
                        Text(
                            stringResource(k.kind.label()) + " · " + pluralStringResource(R.plurals.asset_count, k.count, k.count),
                            color = LifeColors.Text, fontSize = 13.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                        Text(if (k.value > 0) Rupees.short(k.value) else "—", color = LifeColors.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        if (k.value > 0) Text("  ${Math.round(Money.share(k.value, s.total) * 100)}%", color = LifeColors.TextMuted, fontSize = 12.sp)
                    }
                    Spacer(Modifier.height(5.dp))
                    Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(Color(0x14FFFFFF))) {
                        Box(Modifier.fillMaxWidth(Money.share(k.value, s.total)).height(6.dp).clip(RoundedCornerShape(3.dp)).background(p.accent))
                    }
                }
            }
        }
        val top = st!!.top
        if (top.isNotEmpty()) {
            SectionLabel(stringResource(R.string.worth_biggest))
            GlassCard(radius = 18.dp) {
                top.forEach { a ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onOpenAsset(a.id) }.padding(vertical = 8.dp)) {
                        Text(a.title, color = LifeColors.Text, fontSize = 14.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(Rupees.short(a.value!!), color = LifeColors.Text, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        val unvalued = st!!.unvalued
        if (unvalued.isNotEmpty()) {
            SectionLabel(stringResource(R.string.worth_no_value))
            GlassCard(radius = 18.dp) {
                Text(stringResource(R.string.worth_no_value_body), color = LifeColors.TextMuted, fontSize = 12.sp, lineHeight = 17.sp)
                unvalued.forEach { a ->
                    Text(
                        a.title, color = p.accent, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onOpenAsset(a.id) }.padding(vertical = 8.dp),
                    )
                }
            }
        }
        Text(stringResource(R.string.worth_note), color = LifeColors.TextMuted, fontSize = 12.sp, lineHeight = 17.sp)
    }
}
