package cz.akcomat.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import cz.akcomat.data.Deal
import cz.akcomat.data.kc

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DealsScreen(vm: MainViewModel, modifier: Modifier) {
    val deals by vm.deals.collectAsStateWithLifecycle()
    val f by vm.filters.collectAsStateWithLifecycle()
    val r by vm.refresh.collectAsStateWithLifecycle()
    val cats by vm.categories.collectAsStateWithLifecycle()
    val last by vm.lastRefresh.collectAsStateWithLifecycle()
    val loc by vm.localityName.collectAsStateWithLifecycle()
    var detail by remember { mutableStateOf<Deal?>(null) }
    var sortMenu by remember { mutableStateOf(false) }

    Column(modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                Column {
                    Text("Akce z letáků")
                    Text(
                        loc.substringBefore(',') + " · " + (if (last > 0) "aktualizováno " + ago(last) else "zatím nestaženo"),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            },
            actions = {
                IconButton(onClick = { vm.doRefresh() }, enabled = !r.running) { Icon(Icons.Filled.Refresh, "Obnovit") }
            }
        )
        UpdateCard()
        if (r.running) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                Text("Stahuji akce… ${r.done}/${r.total} kategorií", style = MaterialTheme.typography.bodySmall)
                if (r.total > 0) LinearProgressIndicator(progress = { r.done / r.total.toFloat() }, modifier = Modifier.fillMaxWidth())
                else LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        }
        r.error?.let {
            Text("Některé akce se nepodařilo stáhnout:\n$it", color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
        }
        OutlinedTextField(
            value = f.query, onValueChange = { vm.setFilters(f.copy(query = it)) },
            placeholder = { Text("Hledat (máslo, káva, kuřecí…)") },
            leadingIcon = { Icon(Icons.Filled.Search, null) },
            trailingIcon = { if (f.query.isNotEmpty()) IconButton(onClick = { vm.setFilters(f.copy(query = "")) }) { Icon(Icons.Filled.Clear, "Smazat") } },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)
        )
        LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(MAIN_SHOPS.toList()) { s ->
                FilterChip(selected = s in f.shops, onClick = {
                    vm.setFilters(f.copy(shops = if (s in f.shops) f.shops - s else f.shops + s))
                }, label = { Text(s.removeSuffix(" Market")) })
            }
            item {
                FilterChip(selected = f.otherShops, onClick = { vm.setFilters(f.copy(otherShops = !f.otherShops)) },
                    label = { Text("Další obchody") })
            }
        }
        LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            item {
                FilterChip(selected = f.onlyHabits, onClick = { vm.setFilters(f.copy(onlyHabits = !f.onlyHabits)) },
                    leadingIcon = { Icon(Icons.Filled.Star, null, Modifier.size(16.dp)) }, label = { Text("Co kupujeme") })
            }
            item { FilterChip(selected = f.category == null, onClick = { vm.setFilters(f.copy(category = null)) }, label = { Text("Vše") }) }
            items(cats) { c ->
                FilterChip(selected = f.category == c, onClick = { vm.setFilters(f.copy(category = if (f.category == c) null else c)) }, label = { Text(c) })
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("${deals.size} akcí", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
            Box {
                TextButton(onClick = { sortMenu = true }) { Text("Řadit: ${f.sort.label}") }
                DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                    Sort.entries.forEach { s ->
                        DropdownMenuItem(text = { Text(s.label) }, onClick = { vm.setFilters(f.copy(sort = s)); sortMenu = false })
                    }
                }
            }
        }
        if (deals.isEmpty() && !r.running) {
            Text(
                if (f.query.isNotBlank() || f.onlyHabits || f.category != null) "Nic neodpovídá výběru."
                else "Zatím žádné akce. Klepni na obnovit vpravo nahoře.",
                modifier = Modifier.padding(24.dp)
            )
        }
        LazyColumn(contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(deals, key = { it.deal.id }) { d -> DealCard(d, onOpen = { detail = d.deal }, onAdd = { vm.add(d.deal) }) }
        }
    }
    detail?.let { DealDetailSheet(vm, it) { detail = null } }
}

@Composable
fun ShopBadge(shop: String) {
    Text(
        shop.removeSuffix(" Market"), color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(shopColor(shop)).padding(horizontal = 6.dp, vertical = 1.dp)
    )
}

@Composable
fun DealCard(d: DealUi, onOpen: () -> Unit, onAdd: () -> Unit) {
    val deal = d.deal
    Card(Modifier.fillMaxWidth().clickable(onClick = onOpen)) {
        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(60.dp).clip(RoundedCornerShape(8.dp)).background(Color.White), contentAlignment = Alignment.Center) {
                if (deal.imageUrl != null) AsyncImage(model = deal.imageUrl, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.size(56.dp))
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (d.habit) Icon(Icons.Filled.Star, "Kupujeme často", tint = Color(0xFFF9A825), modifier = Modifier.size(16.dp).padding(end = 2.dp))
                    Text(deal.name, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                Text(listOf(deal.amount, deal.unitPrice).filter { it.isNotBlank() }.joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ShopBadge(deal.shop)
                    Text(deal.validityText, style = MaterialTheme.typography.bodySmall)
                }
                if (deal.club.isNotBlank()) Text(deal.club, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary)
                if (d.cheapest) Text("Nejlevnější z vybraných obchodů", style = MaterialTheme.typography.labelSmall, color = Color(0xFF2E7D32))
                else if (d.others > 0) Text("V akci i v dalších ${d.others} obch.", style = MaterialTheme.typography.labelSmall)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(kc(deal.price), fontWeight = FontWeight.Bold, fontSize = 18.sp)
                deal.originalPrice?.let { Text(kc(it), style = MaterialTheme.typography.bodySmall, textDecoration = TextDecoration.LineThrough) }
                deal.discountPct?.let {
                    Text("–$it %", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(Color(0xFFD32F2F)).padding(horizontal = 4.dp))
                }
                FilledTonalIconButton(onClick = onAdd, modifier = Modifier.size(36.dp)) {
                    Icon(if (d.inBasket) Icons.Filled.Check else Icons.Filled.Add, "Do košíku")
                }
            }
        }
    }
}

fun ago(ms: Long): String {
    val min = (System.currentTimeMillis() - ms) / 60_000
    return when {
        min < 2 -> "právě teď"
        min < 60 -> "před $min min"
        min < 60 * 24 -> "před ${min / 60} h"
        else -> "před ${min / 1440} dny"
    }
}
