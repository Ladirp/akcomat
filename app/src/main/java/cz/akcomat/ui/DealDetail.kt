package cz.akcomat.ui

import android.Manifest
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cz.akcomat.data.Notifier
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cz.akcomat.data.Deal
import cz.akcomat.data.Verdict
import cz.akcomat.data.kc

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DealDetailSheet(vm: MainViewModel, deal: Deal, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val cs = MaterialTheme.colorScheme
    var verdict by remember(deal.id) { mutableStateOf<Verdict?>(null) }
    var others by remember(deal.id) { mutableStateOf<List<Deal>>(emptyList()) }
    val watches by vm.watches.collectAsStateWithLifecycle()
    val watched = watches.any { it.key == deal.groupId }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(deal.id) {
        others = vm.others(deal)
        verdict = vm.verdict(deal)
    }
    ModalBottomSheet(onDismissRequest = onClose, containerColor = cs.surfaceContainerLow) {
        Column(
            Modifier.padding(horizontal = 20.dp).padding(bottom = 28.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ProductImage(deal.imageUrl, 104.dp)
                Spacer(Modifier.width(16.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ShopBadge(deal.shop)
                    Text(deal.name, style = MaterialTheme.typography.titleLarge)
                    if (deal.amount.isNotBlank()) Text(deal.amount, style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                }
            }

            Row(verticalAlignment = Alignment.Bottom) {
                Text(kc(deal.price), fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold, fontSize = 36.sp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.padding(bottom = 6.dp)) {
                    deal.discountPct?.let { DiscountPill(it) }
                    deal.originalPrice?.let { Text(kc(it), color = cs.onSurfaceVariant, textDecoration = TextDecoration.LineThrough, style = MaterialTheme.typography.bodySmall) }
                }
                Spacer(Modifier.weight(1f))
                if (deal.unitPrice.isNotBlank()) Text(deal.unitPrice, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, modifier = Modifier.padding(bottom = 8.dp))
            }

            val facts = listOfNotNull(
                deal.validityText.takeIf { it.isNotBlank() }?.let { "Platnost" to it },
                deal.club.takeIf { it.isNotBlank() }?.let { "Podmínka" to it },
                deal.note.takeIf { it.isNotBlank() }?.let { "Poznámka" to it },
            )
            if (facts.isNotEmpty()) Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(cs.surfaceContainerHigh).padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                facts.forEach { (k, v) ->
                    Row {
                        Text(k, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, modifier = Modifier.width(84.dp))
                        Text(v, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            VerdictCard(verdict, deal)

            if (others.isNotEmpty()) {
                Column {
                    SectionTitle("Stejný výrobek jinde")
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(cs.surfaceContainerHigh)) {
                        others.forEachIndexed { i, o ->
                            if (i > 0) HorizontalDivider(color = cs.outlineVariant)
                            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    ShopBadge(o.shop)
                                    val sub = listOf(o.amount, o.validityText, o.club).filter { it.isNotBlank() }.joinToString("  ·  ")
                                    if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                                }
                                val cheaper = o.price < deal.price
                                Text(kc(o.price), fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold, fontSize = 18.sp,
                                    color = if (cheaper) LocalExtra.current.saving else cs.onSurface)
                            }
                        }
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = { vm.add(deal); onClose() }, modifier = Modifier.weight(1f).height(48.dp)) {
                    Icon(Icons.Filled.ShoppingCart, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Do košíku")
                }
                OutlinedButton(onClick = { runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(deal.url))) } },
                    modifier = Modifier.weight(1f).height(48.dp)) {
                    Text(if (deal.shop.startsWith("Rohlík")) "Na Rohlíku" else "V letáku")
                }
            }
            OutlinedButton(onClick = {
                if (watched) vm.unwatch(deal.groupId) else {
                    vm.watch(deal)
                    if (Build.VERSION.SDK_INT >= 33 && !Notifier.canNotify(ctx)) permLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }, modifier = Modifier.fillMaxWidth().height(48.dp)) {
                Icon(Icons.Filled.Notifications, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp))
                Text(if (watched) "Hlídáno – zrušit hlídání" else "Hlídat a upozornit, až bude v akci")
            }
            Text("Zdroj: Kupi.cz a Rohlik.cz", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
        }
    }
}

@Composable
private fun VerdictCard(v: Verdict?, deal: Deal) {
    val cs = MaterialTheme.colorScheme
    val color = v?.let { verdictColor(it.level) } ?: cs.outline
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).clip(RoundedCornerShape(16.dp)).background(color.copy(alpha = 0.12f))) {
        Box(Modifier.width(5.dp).fillMaxHeight().background(color))
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("JE TO OPRAVDU SLEVA?", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant, letterSpacing = 1.sp)
            if (v == null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(10.dp))
                    Text("Porovnávám s historií cen…", style = MaterialTheme.typography.bodyMedium)
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val icon = when (v.level) {
                        Verdict.Level.TOP, Verdict.Level.GOOD -> Icons.Filled.CheckCircle
                        Verdict.Level.OK, Verdict.Level.BAD -> Icons.Filled.Warning
                        Verdict.Level.UNKNOWN -> Icons.Filled.Info
                    }
                    Icon(icon, null, tint = color, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(v.title, style = MaterialTheme.typography.titleSmall, color = cs.onSurface)
                }
                v.lines.forEach { Text("•  $it", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant) }
                if (deal.productId == null && deal.shop.startsWith("Rohlík")) {
                    Text("U Rohlíku historii cen nemáme – porovnej s ostatními obchody.", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                }
            }
        }
    }
}

