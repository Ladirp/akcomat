package cz.akcomat.ui

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cz.akcomat.data.shopLabel
import cz.akcomat.data.BasketItem
import cz.akcomat.data.kc

private const val ANYWHERE = "Kdekoli"

@Composable
fun BasketScreen(vm: MainViewModel, modifier: Modifier) {
    val ctx = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val items by vm.basket.collectAsStateWithLifecycle()
    var newName by remember { mutableStateOf("") }
    var newShop by remember { mutableStateOf(ANYWHERE) }
    val groups = items.groupBy { it.shop }.toSortedMap(compareBy<String> { it == ANYWHERE }.thenBy { it })
    val open = items.filter { !it.checked }
    val total = open.sumOf { (it.price ?: 0.0) * it.qty }
    val checkedCount = items.size - open.size
    val saving = open.sumOf { saving(it) }

    Column(modifier.fillMaxSize()) {
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                ScreenTitle("Košík") {
                    FilledTonalIconButton(enabled = open.isNotEmpty(), onClick = {
                        ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain")
                            .putExtra(Intent.EXTRA_TEXT, shareText(items)), "Poslat nákupní seznam"))
                    }) { Icon(Icons.Filled.Share, "Sdílet seznam") }
                }
            }
            item { HouseholdCard(vm) }
            if (items.isNotEmpty()) item {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(CardShape).background(cs.primaryContainer).padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Zbývá nakoupit", style = MaterialTheme.typography.labelLarge, color = cs.onPrimaryContainer)
                        Text("${open.size} položek  ·  ${groups.keys.count { k -> groups[k]!!.any { !it.checked } }} obchodů",
                            style = MaterialTheme.typography.bodySmall, color = cs.onPrimaryContainer.copy(alpha = 0.8f))
                        if (saving >= 1) Text("Díky akcím ušetříš ${kc(Math.round(saving * 10) / 10.0)}",
                            style = MaterialTheme.typography.labelLarge, color = cs.onPrimaryContainer, modifier = Modifier.padding(top = 4.dp))
                    }
                    Text(kc(Math.round(total * 10) / 10.0), fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold, fontSize = 30.sp,
                        color = cs.onPrimaryContainer)
                }
            }
            item {
                Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextField(
                        value = newName, onValueChange = { newName = it }, singleLine = true,
                        placeholder = { Text("Přidat vlastní položku…") },
                        trailingIcon = {
                            IconButton(onClick = { vm.addManual(newName, newShop); newName = "" }, enabled = newName.isNotBlank()) {
                                Icon(Icons.Filled.Add, "Přidat")
                            }
                        },
                        shape = RoundedCornerShape(28.dp),
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = cs.surfaceContainerHigh, unfocusedContainerColor = cs.surfaceContainerHigh,
                            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (newName.isNotBlank()) LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(listOf(ANYWHERE) + MAIN_SHOPS.toList()) { s ->
                            FilterChip(selected = newShop == s, onClick = { newShop = s }, label = { Text(shopLabel(s)) },
                                shape = RoundedCornerShape(50),
                                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = cs.primaryContainer))
                        }
                    }
                }
            }
            if (items.isEmpty()) item {
                EmptyState(Icons.Filled.ShoppingCart, "Košík je prázdný", "V záložce Akce přidáš zboží tlačítkem +. Vlastní položky (třeba chleba) napiš do pole výše.")
            }
            groups.forEach { (shop, list) ->
                item(key = "g-$shop") { ShopSection(shop, list, vm) }
            }
        }
        if (checkedCount > 0) {
            Button(
                onClick = { vm.finishShopping { n -> Toast.makeText(ctx, "Uloženo do historie: $n položek", Toast.LENGTH_SHORT).show() } },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp).height(52.dp),
                shape = RoundedCornerShape(16.dp)
            ) {
                Icon(Icons.Filled.Check, null); Spacer(Modifier.width(8.dp))
                Text("Nakoupeno – uložit $checkedCount do historie")
            }
        }
    }
}

@Composable
private fun ShopSection(shop: String, list: List<BasketItem>, vm: MainViewModel) {
    val cs = MaterialTheme.colorScheme
    val sub = list.filter { !it.checked }.sumOf { (it.price ?: 0.0) * it.qty }
    val save = list.filter { !it.checked }.sumOf { saving(it) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(CardShape).background(cs.surfaceContainerLow)) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(if (shop == ANYWHERE) cs.outline else shopColor(shop)))
            Spacer(Modifier.width(8.dp))
            Text(shopLabel(shop), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Column(horizontalAlignment = Alignment.End) {
                if (sub > 0) Text(kc(Math.round(sub * 10) / 10.0), fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                if (save >= 1) Text("ušetříš ${kc(Math.round(save * 10) / 10.0)}", style = MaterialTheme.typography.labelSmall, color = LocalExtra.current.saving)
            }
        }
        list.forEachIndexed { i, item ->
            if (i > 0) HorizontalDivider(Modifier.padding(start = 56.dp), color = cs.outlineVariant)
            BasketRow(item, vm)
        }
        Spacer(Modifier.height(6.dp))
    }
}

@Composable
private fun BasketRow(i: BasketItem, vm: MainViewModel) {
    val cs = MaterialTheme.colorScheme
    val expired = i.validTo != null && i.validTo < System.currentTimeMillis()
    val dim = if (i.checked) cs.onSurfaceVariant.copy(alpha = 0.6f) else cs.onSurface
    Row(Modifier.fillMaxWidth().clickable { vm.update(i.copy(checked = !i.checked)) }.padding(start = 4.dp, end = 8.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = i.checked, onCheckedChange = { vm.update(i.copy(checked = it)) },
            colors = CheckboxDefaults.colors(checkedColor = cs.primary))
        Column(Modifier.weight(1f)) {
            Text(i.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = dim,
                textDecoration = if (i.checked) TextDecoration.LineThrough else null)
            val sub = listOfNotNull(i.amount.takeIf { it.isNotBlank() }, i.price?.let { kc(it) + " / ks" }).joinToString("  ·  ")
            if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            if (expired && !i.checked) Text("Akce už skončila", style = MaterialTheme.typography.labelSmall, color = cs.error)
        }
        QtyStepper(i.qty, onMinus = { if (i.qty > 1) vm.update(i.copy(qty = i.qty - 1)) else vm.delete(i) }, onPlus = { vm.update(i.copy(qty = i.qty + 1)) })
        IconButton(onClick = { vm.delete(i) }, modifier = Modifier.size(36.dp)) {
            Icon(Icons.Filled.Close, "Odebrat", tint = cs.onSurfaceVariant, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun QtyStepper(qty: Int, onMinus: () -> Unit, onPlus: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier.clip(RoundedCornerShape(50)).border(1.dp, cs.outline, RoundedCornerShape(50)),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("–", fontSize = 18.sp, modifier = Modifier.clickable(onClick = onMinus).padding(horizontal = 10.dp, vertical = 2.dp))
        Text("$qty", style = MaterialTheme.typography.labelLarge)
        Text("+", fontSize = 18.sp, modifier = Modifier.clickable(onClick = onPlus).padding(horizontal = 10.dp, vertical = 2.dp))
    }
}

private fun saving(i: BasketItem): Double {
    val o = i.originalPrice ?: return 0.0
    val p = i.price ?: return 0.0
    return if (o > p) (o - p) * i.qty else 0.0
}

private fun shareText(items: List<BasketItem>): String = buildString {
    appendLine("🛒 Nákupní seznam (Akcomat)")
    items.filter { !it.checked }.groupBy { it.shop }.forEach { (shop, list) ->
        appendLine()
        appendLine(shop.uppercase())
        list.forEach { i ->
            append("☐ ")
            if (i.qty > 1) append("${i.qty}× ")
            append(i.name)
            if (i.amount.isNotBlank()) append(" (${i.amount})")
            i.price?.let { append(" – ${kc(it)}") }
            appendLine()
        }
    }
}
