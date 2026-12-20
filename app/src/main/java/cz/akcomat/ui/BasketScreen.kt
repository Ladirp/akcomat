package cz.akcomat.ui

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cz.akcomat.data.BasketItem
import cz.akcomat.data.kc

private const val ANYWHERE = "Kdekoli"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BasketScreen(vm: MainViewModel, modifier: Modifier) {
    val ctx = LocalContext.current
    val items by vm.basket.collectAsStateWithLifecycle()
    var newName by remember { mutableStateOf("") }
    var newShop by remember { mutableStateOf(ANYWHERE) }
    val groups = items.groupBy { it.shop }.toSortedMap(compareBy<String> { it == ANYWHERE }.thenBy { it })
    val total = items.filter { !it.checked }.sumOf { (it.price ?: 0.0) * it.qty }
    val checkedCount = items.count { it.checked }

    Column(modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                Column {
                    Text("Nákupní košík")
                    if (items.isNotEmpty()) Text("Zbývá nakoupit za ${kc(Math.round(total * 10) / 10.0)}", style = MaterialTheme.typography.bodySmall)
                }
            },
            actions = {
                IconButton(enabled = items.isNotEmpty(), onClick = {
                    ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain")
                        .putExtra(Intent.EXTRA_TEXT, shareText(items)), "Poslat nákupní seznam"))
                }) { Icon(Icons.Filled.Share, "Sdílet seznam") }
            }
        )
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(value = newName, onValueChange = { newName = it }, singleLine = true,
                placeholder = { Text("Přidat vlastní položku") }, modifier = Modifier.weight(1f))
            IconButton(onClick = { vm.addManual(newName, newShop); newName = "" }, enabled = newName.isNotBlank()) {
                Icon(Icons.Filled.Add, "Přidat")
            }
        }
        if (newName.isNotBlank()) {
            LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(listOf(ANYWHERE) + MAIN_SHOPS.toList()) { s ->
                    FilterChip(selected = newShop == s, onClick = { newShop = s }, label = { Text(s.removeSuffix(" Market")) })
                }
            }
        }
        if (items.isEmpty()) {
            Text("Košík je prázdný. V záložce Akce přidáš zboží tlačítkem +.", modifier = Modifier.padding(24.dp))
        }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            groups.forEach { (shop, list) ->
                item(key = "h-$shop") {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
                        if (shop == ANYWHERE) Text(shop, fontWeight = FontWeight.Bold) else ShopBadge(shop)
                        val sub = list.filter { !it.checked }.sumOf { (it.price ?: 0.0) * it.qty }
                        if (sub > 0) Text("  ${kc(Math.round(sub * 10) / 10.0)}", style = MaterialTheme.typography.bodySmall)
                    }
                }
                items(list, key = { it.id }) { BasketRow(it, vm) }
            }
        }
        if (checkedCount > 0) {
            Button(onClick = {
                vm.finishShopping { n -> Toast.makeText(ctx, "Uloženo do historie: $n položek", Toast.LENGTH_SHORT).show() }
            }, modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                Text("Nakoupeno – uložit $checkedCount odškrtnutých do historie")
            }
        }
    }
}

@Composable
private fun BasketRow(i: BasketItem, vm: MainViewModel) {
    val expired = i.validTo != null && i.validTo < System.currentTimeMillis()
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = i.checked, onCheckedChange = { vm.update(i.copy(checked = it)) })
            Column(Modifier.weight(1f)) {
                Text(i.name, fontWeight = FontWeight.Medium, textDecoration = if (i.checked) TextDecoration.LineThrough else null)
                val sub = listOfNotNull(i.amount.takeIf { it.isNotBlank() }, i.price?.let { kc(it) + "/ks" }).joinToString(" · ")
                if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.bodySmall)
                if (expired) Text("Akce už skončila", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
            TextButton(onClick = { if (i.qty > 1) vm.update(i.copy(qty = i.qty - 1)) }) { Text("–") }
            Text("${i.qty}×")
            TextButton(onClick = { vm.update(i.copy(qty = i.qty + 1)) }) { Text("+") }
            IconButton(onClick = { vm.delete(i) }) { Icon(Icons.Filled.Delete, "Odebrat") }
        }
    }
}

private fun shareText(items: List<BasketItem>): String = buildString {
    appendLine("Nákupní seznam (Akčomat)")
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
