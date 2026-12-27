package cz.akcomat.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cz.akcomat.data.Deal
import cz.akcomat.data.kc

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DealsScreen(vm: MainViewModel, modifier: Modifier) {
    val deals by vm.deals.collectAsStateWithLifecycle()
    val f by vm.filters.collectAsStateWithLifecycle()
    val r by vm.refresh.collectAsStateWithLifecycle()
    val cats by vm.categories.collectAsStateWithLifecycle()
    val last by vm.lastRefresh.collectAsStateWithLifecycle()
    val loc by vm.localityName.collectAsStateWithLifecycle()
    val hint by vm.searchHint.collectAsStateWithLifecycle()
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var detail by remember { mutableStateOf<Deal?>(null) }
    val cs = MaterialTheme.colorScheme

    LazyColumn(
        modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            ScreenTitle("Akce z letáků") {
                FilledTonalIconButton(onClick = { vm.doRefresh() }, enabled = !r.running) { Icon(Icons.Filled.Refresh, "Obnovit") }
            }
            Row(Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.LocationOn, null, tint = cs.primary, modifier = Modifier.size(16.dp))
                Text(" " + loc.substringBefore(','), style = MaterialTheme.typography.labelLarge)
                Text("  ·  " + (if (last > 0) "aktualizováno " + ago(last) else "zatím nestaženo"),
                    style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            }
        }
        item { UpdateCard() }
        stickyHeader {
            Column(Modifier.fillMaxWidth().background(cs.background).padding(top = 6.dp, bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TextField(
                    value = f.query, onValueChange = { vm.setFilters(f.copy(query = it)) },
                    placeholder = { Text("Hledat máslo, kávu, kuřecí…") },
                    leadingIcon = { Icon(Icons.Filled.Search, null) },
                    trailingIcon = { if (f.query.isNotEmpty()) IconButton(onClick = { vm.setFilters(f.copy(query = "")) }) { Icon(Icons.Filled.Clear, "Smazat") } },
                    singleLine = true,
                    shape = RoundedCornerShape(28.dp),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = cs.surfaceContainerHigh, unfocusedContainerColor = cs.surfaceContainerHigh,
                        focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                    ),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                )
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(MAIN_SHOPS.toList()) { s ->
                        val sel = s in f.shops
                        FilterChip(
                            selected = sel,
                            onClick = { vm.setFilters(f.copy(shops = if (sel) f.shops - s else f.shops + s)) },
                            label = { Text(s.removeSuffix(" Market")) },
                            leadingIcon = { Box(Modifier.size(8.dp).clip(CircleShape).background(shopColor(s))) },
                            shape = RoundedCornerShape(50),
                            colors = chipColors(),
                        )
                    }
                    item {
                        FilterChip(selected = f.otherShops, onClick = { vm.setFilters(f.copy(otherShops = !f.otherShops)) },
                            label = { Text("Další obchody") }, shape = RoundedCornerShape(50), colors = chipColors())
                    }
                }
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        FilterChip(selected = f.onlyWatched, onClick = { vm.setFilters(f.copy(onlyWatched = !f.onlyWatched)) },
                            leadingIcon = { Icon(Icons.Filled.Notifications, null, Modifier.size(16.dp), tint = cs.tertiary) },
                            label = { Text("Hlídané") }, shape = RoundedCornerShape(50), colors = chipColors())
                    }
                    item {
                        FilterChip(selected = f.onlyHabits, onClick = { vm.setFilters(f.copy(onlyHabits = !f.onlyHabits)) },
                            leadingIcon = { Icon(Icons.Filled.Star, null, Modifier.size(16.dp), tint = LocalExtra.current.star) },
                            label = { Text("Co kupujeme") }, shape = RoundedCornerShape(50), colors = chipColors())
                    }
                    item {
                        FilterChip(selected = f.category == null, onClick = { vm.setFilters(f.copy(category = null)) },
                            label = { Text("Vše") }, shape = RoundedCornerShape(50), colors = chipColors())
                    }
                    items(cats) { c ->
                        FilterChip(selected = f.category == c, onClick = { vm.setFilters(f.copy(category = if (f.category == c) null else c)) },
                            label = { Text(c) }, shape = RoundedCornerShape(50), colors = chipColors())
                    }
                }
            }
        }
        if (r.running) item {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(CardShape).background(cs.primaryContainer).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    if (r.total > 0) "Stahuji akce… ${r.done} z ${r.total} kategorií" else "Připojuji se…",
                    style = MaterialTheme.typography.labelLarge, color = cs.onPrimaryContainer
                )
                if (r.total > 0) LinearProgressIndicator(progress = { r.done / r.total.toFloat() }, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp)))
                else LinearProgressIndicator(Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp)))
            }
        }
        r.error?.let { err ->
            item {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(CardShape).background(cs.errorContainer).padding(14.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(Icons.Filled.Warning, null, tint = cs.onErrorContainer, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text("Některé akce se nepodařilo stáhnout", style = MaterialTheme.typography.labelLarge, color = cs.onErrorContainer)
                        Text(err, style = MaterialTheme.typography.bodySmall, color = cs.onErrorContainer)
                        androidx.compose.material3.TextButton(onClick = { shareBlackBox(ctx) }) { Text("Poslat záznam černé skříňky") }
                    }
                }
            }
        }
        if (hint.kupiMissing && !r.running) item {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(CardShape).background(cs.errorContainer).padding(14.dp),
                verticalAlignment = Alignment.Top
            ) {
                Icon(Icons.Filled.Warning, null, tint = cs.onErrorContainer, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Column {
                    Text("Akce Lidlu, Kauflandu a Penny se nepodařilo načíst. Zkus obnovit; když to nepomůže, pošli záznam.",
                        style = MaterialTheme.typography.bodySmall, color = cs.onErrorContainer)
                    androidx.compose.material3.TextButton(onClick = { shareBlackBox(ctx) }) { Text("Poslat záznam černé skříňky") }
                }
            }
        }
        item { ResultsBar(deals.size, f, vm) }
        if (deals.isEmpty()) {
            if (r.running) items(5) { Box(Modifier.padding(horizontal = 16.dp)) { SkeletonCard() } }
            else item {
                if (f.query.isNotBlank() && hint.hiddenCount > 0) Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                    EmptyState(Icons.Filled.Search, "„${f.query}“ je v akci jinde",
                        "Ve vybraných obchodech teď není, ale ${hint.hiddenCount}× ho najdeš v: ${hint.hiddenShops.joinToString(", ")}.")
                    androidx.compose.material3.Button(onClick = { vm.showAllShops() }) { Text("Ukázat všechny obchody") }
                    androidx.compose.material3.TextButton(onClick = { vm.watchKeyword(f.query) }) { Text("Hlídat „${f.query}“ ve vybraných obchodech") }
                }
                else if (f.query.isNotBlank()) Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                    EmptyState(Icons.Filled.Search, "„${f.query}“ teď v akci není",
                        "Hledám jen v aktuálních akcích. Zapni hlídání a dám vědět, až bude ve slevě.")
                    androidx.compose.material3.Button(onClick = { vm.watchKeyword(f.query) }) { Text("Hlídat „${f.query}“") }
                }
                else if (f.onlyHabits || f.onlyWatched || f.category != null)
                    EmptyState(Icons.Filled.Search, "Nic nenalezeno", "Zkus zrušit některý filtr.")
                else EmptyState(Icons.Filled.Refresh, "Zatím žádné akce", "Klepni na tlačítko obnovit vpravo nahoře a stáhnu aktuální letáky.")
            }
        }
        items(deals, key = { it.deal.id }) { d ->
            Box(Modifier.padding(horizontal = 16.dp).animateItem()) {
                DealCard(d, vm, onOpen = { detail = d.deal }, onAdd = { vm.add(d.deal) })
            }
        }
    }
    detail?.let { DealDetailSheet(vm, it) { detail = null } }
}

@Composable
private fun ResultsBar(count: Int, f: Filters, vm: MainViewModel) {
    var menu by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(akciText(count), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Box {
            Row(Modifier.clip(RoundedCornerShape(50)).clickable { menu = true }.padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(f.sort.label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Icon(Icons.Filled.KeyboardArrowDown, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                Sort.entries.forEach { s ->
                    DropdownMenuItem(text = { Text(s.label) }, onClick = { vm.setFilters(f.copy(sort = s)); menu = false },
                        trailingIcon = { if (s == f.sort) Icon(Icons.Filled.Check, null) })
                }
            }
        }
    }
}

private fun akciText(n: Int) = when {
    n == 1 -> "1 akce"
    n in 2..4 -> "$n akce"
    else -> "$n akcí"
}

@Composable
private fun chipColors() = FilterChipDefaults.filterChipColors(
    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DealCard(d: DealUi, vm: MainViewModel, onOpen: () -> Unit, onAdd: () -> Unit) {
    val deal = d.deal
    var verdict by remember(deal.id) { mutableStateOf<cz.akcomat.data.Verdict?>(null) }
    LaunchedEffect(deal.id) { verdict = vm.cardVerdict(deal) }
    val cs = MaterialTheme.colorScheme
    val x = LocalExtra.current
    Row(
        Modifier.fillMaxWidth().clip(CardShape).background(cs.surfaceContainerLow).clickable(onClick = onOpen).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ProductImage(deal.imageUrl, 76.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ShopBadge(deal.shop)
                if (deal.validityText.isNotBlank()) {
                    Text("  " + deal.validityText, style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Text(deal.name, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val sub = listOf(deal.amount, deal.unitPrice).filter { it.isNotBlank() }.joinToString("  ·  ")
            if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val v = verdict?.takeIf { it.short.isNotBlank() }
            val tags = v != null || d.watched || d.habit || d.cheapest || d.others > 0 || deal.club.isNotBlank()
            if (tags) FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(top = 2.dp)) {
                if (v != null) Tag(v.short, verdictColor(v.level))
                if (d.watched) Tag("Hlídané", cs.tertiary, Icons.Filled.Notifications)
                if (d.habit) Tag("Kupujeme", x.star, Icons.Filled.Star)
                if (d.cheapest) Tag("Nejlevnější", x.saving)
                else if (d.others > 0) Tag("+${d.others} obch.", cs.onSurfaceVariant)
                if (deal.club.isNotBlank()) Tag("s kartou", cs.tertiary)
            }
        }
        Spacer(Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            deal.discountPct?.let { DiscountPill(it) }
            Text(kc(deal.price), fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold, fontSize = 22.sp, color = cs.onSurface)
            deal.originalPrice?.let {
                Text(kc(it), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, textDecoration = TextDecoration.LineThrough)
            }
            Spacer(Modifier.height(2.dp))
            run {
                if (d.inBasket) {
                    FilledTonalIconButton(onClick = onAdd, modifier = Modifier.size(36.dp)) { Icon(Icons.Filled.Check, "V košíku – přidat další kus", Modifier.size(20.dp)) }
                } else {
                    FilledIconButton(onClick = onAdd, modifier = Modifier.size(36.dp),
                        colors = IconButtonDefaults.filledIconButtonColors(containerColor = cs.primary, contentColor = cs.onPrimary)) {
                        Icon(Icons.Filled.Add, "Do košíku", Modifier.size(20.dp))
                    }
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
