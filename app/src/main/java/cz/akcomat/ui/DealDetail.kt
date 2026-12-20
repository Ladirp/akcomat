package cz.akcomat.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cz.akcomat.data.Deal
import cz.akcomat.data.Verdict
import cz.akcomat.data.kc

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DealDetailSheet(vm: MainViewModel, deal: Deal, onClose: () -> Unit) {
    val ctx = LocalContext.current
    var verdict by remember(deal.id) { mutableStateOf<Verdict?>(null) }
    var others by remember(deal.id) { mutableStateOf<List<Deal>>(emptyList()) }
    LaunchedEffect(deal.id) {
        others = vm.others(deal)
        verdict = vm.verdict(deal)
    }
    ModalBottomSheet(onDismissRequest = onClose) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(deal.name, style = MaterialTheme.typography.titleLarge)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ShopBadge(deal.shop)
                Text(kc(deal.price), fontWeight = FontWeight.Bold, fontSize = 22.sp)
                Text(deal.amount)
                deal.discountPct?.let { Text("–$it %", color = Color(0xFFD32F2F), fontWeight = FontWeight.Bold) }
            }
            if (deal.unitPrice.isNotBlank()) Text(deal.unitPrice, style = MaterialTheme.typography.bodySmall)
            if (deal.validityText.isNotBlank()) Text("Platnost: ${deal.validityText}")
            if (deal.note.isNotBlank()) Text(deal.note, style = MaterialTheme.typography.bodyMedium)
            if (deal.club.isNotBlank()) Text(deal.club, color = MaterialTheme.colorScheme.tertiary)

            Card(colors = CardDefaults.cardColors(containerColor = (verdict?.let { verdictColor(it.level) } ?: Color.Gray).copy(alpha = 0.15f))) {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Je to opravdu sleva?", style = MaterialTheme.typography.labelLarge)
                    val v = verdict
                    if (v == null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                            Text("  Porovnávám s historií cen…")
                        }
                    } else {
                        Text(v.title, fontWeight = FontWeight.Bold, color = verdictColor(v.level))
                        v.lines.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
                        if (deal.productId == null && deal.shop.startsWith("Rohlík")) {
                            Text("U Rohlíku historii cen nemáme, srovnej s ostatními obchody níže nebo v záložce Akce.", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }

            if (others.isNotEmpty()) {
                Text("Stejný výrobek jinde v akci", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 4.dp))
                others.forEach { o ->
                    HorizontalDivider()
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            ShopBadge(o.shop)
                            Text(listOf(o.amount, o.validityText).filter { it.isNotBlank() }.joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                            if (o.club.isNotBlank()) Text(o.club, style = MaterialTheme.typography.bodySmall)
                        }
                        Text(kc(o.price), fontWeight = FontWeight.Bold,
                            color = if (o.price < deal.price) Color(0xFF2E7D32) else MaterialTheme.colorScheme.onSurface)
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                Button(onClick = { vm.add(deal); onClose() }) { Text("Do košíku") }
                OutlinedButton(onClick = {
                    runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(deal.url))) }
                }) { Text(if (deal.shop.startsWith("Rohlík")) "Otevřít na Rohlíku" else "Ukázat v letáku") }
            }
            Text("Zdroj: Kupi.cz a Rohlik.cz", style = MaterialTheme.typography.labelSmall)
        }
    }
}
