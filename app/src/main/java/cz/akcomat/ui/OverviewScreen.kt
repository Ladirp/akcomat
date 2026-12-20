package cz.akcomat.ui

import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cz.akcomat.data.Habit
import cz.akcomat.data.Locality
import cz.akcomat.data.Updater
import cz.akcomat.data.kc
import cz.akcomat.data.normalize
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OverviewScreen(vm: MainViewModel, modifier: Modifier) {
    val ctx = LocalContext.current
    val habits by vm.habits.collectAsStateWithLifecycle()
    val deals by vm.allDeals.collectAsStateWithLifecycle()
    val loc by vm.localityName.collectAsStateWithLifecycle()
    var locDialog by remember { mutableStateOf(false) }
    var checkMsg by remember { mutableStateOf<String?>(null) }
    var update by remember { mutableStateOf<Updater.Info?>(null) }
    val scope = rememberCoroutineScope()

    Column(modifier.fillMaxSize()) {
        TopAppBar(title = { Text("Přehled") })
        LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Text("Co kupujeme", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Aplikace se učí z nákupů: po nákupu odškrtni položky v košíku a dej „Nakoupeno“. " +
                        "Časem tu uvidíš, co a jak často kupujete, a co z toho je zrovna v akci.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
            if (habits.isEmpty()) item { Text("Zatím žádná historie nákupů.", modifier = Modifier.padding(vertical = 8.dp)) }
            items(habits, key = { it.groupKey }) { h -> HabitCard(h, deals.filter { d -> matches(h, d) }.minByOrNull { it.price }) }

            item { HorizontalDivider(Modifier.padding(vertical = 8.dp)) }
            item {
                Text("Nastavení", style = MaterialTheme.typography.titleMedium)
                Row(Modifier.fillMaxWidth().clickable { locDialog = true }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Lokalita pro akce")
                        Text(loc, style = MaterialTheme.typography.bodySmall)
                    }
                    TextButton(onClick = { locDialog = true }) { Text("Změnit") }
                }
            }
            item {
                Button(onClick = {
                    ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain")
                        .putExtra(Intent.EXTRA_TEXT, Updater.inviteText()), "Pozvat do Akčomatu"))
                }, modifier = Modifier.fillMaxWidth()) { Text("Pozvat – poslat aplikaci dál") }
            }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Akčomat ver.${Updater.installedName(ctx)}", modifier = Modifier.weight(1f))
                    OutlinedButton(onClick = {
                        scope.launch {
                            checkMsg = "Hledám…"
                            update = Updater.check(ctx)
                            checkMsg = if (update == null) "Máš nejnovější verzi." else null
                        }
                    }) { Text("Zkontrolovat aktualizace") }
                }
                checkMsg?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                update?.let { UpdatePanel(it) }
            }
            item {
                Text("Data o akcích: Kupi.cz (Lidl, Kaufland, Penny a další) a Rohlik.cz. Ceny se mohou lišit podle prodejny.",
                    style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 8.dp))
            }
        }
    }
    if (locDialog) LocalityDialog(vm) { locDialog = false }
}

private fun matches(h: Habit, d: cz.akcomat.data.Deal): Boolean =
    d.groupId == h.groupKey || (h.groupKey.startsWith("name-") && h.groupKey.length > 7 && normalize(d.name).contains(h.groupKey.removePrefix("name-")))

@Composable
private fun HabitCard(h: Habit, deal: cz.akcomat.data.Deal?) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(h.name, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                if (h.due) Text("brzy dojde", color = Color(0xFFE65100), style = MaterialTheme.typography.labelMedium)
            }
            val freq = h.intervalDays?.let { "zhruba každých ${Math.round(it)} dní" } ?: "zatím jednou"
            Text("Koupeno ${h.count}×, $freq, naposledy před ${h.daysSinceLast} dny" +
                (h.avgPrice?.let { " · průměrně ${kc(Math.round(it * 10) / 10.0)}" } ?: ""), style = MaterialTheme.typography.bodySmall)
            deal?.let {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                    Text("Teď v akci: ", style = MaterialTheme.typography.bodySmall, color = Color(0xFF2E7D32))
                    ShopBadge(it.shop)
                    Text("  ${kc(it.price)} ${it.validityText}", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun LocalityDialog(vm: MainViewModel, onClose: () -> Unit) {
    var q by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Locality>>(emptyList()) }
    LaunchedEffect(q) {
        if (q.length < 3) { results = emptyList(); return@LaunchedEffect }
        delay(400)
        results = vm.searchLocality(q)
    }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Lokalita pro akce") },
        text = {
            Column {
                OutlinedTextField(value = q, onValueChange = { q = it }, singleLine = true, placeholder = { Text("Město, např. Mohelnice") })
                results.take(6).forEach { l ->
                    Text(l.name, modifier = Modifier.fillMaxWidth().clickable { vm.setLocality(l); onClose() }.padding(vertical = 10.dp))
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Zavřít") } },
        dismissButton = { TextButton(onClick = { vm.setLocality(Locality.MOHELNICE); onClose() }) { Text("Mohelnice") } }
    )
}
