package cz.akcomat.ui

import android.Manifest
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import cz.akcomat.data.shopLabel
import cz.akcomat.data.Notifier
import cz.akcomat.data.Repository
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cz.akcomat.data.Deal
import cz.akcomat.data.Habit
import cz.akcomat.data.Locality
import cz.akcomat.data.Updater
import cz.akcomat.data.kc
import cz.akcomat.data.normalize
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun OverviewScreen(vm: MainViewModel, modifier: Modifier) {
    val ctx = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val habits by vm.habits.collectAsStateWithLifecycle()
    val deals by vm.allDeals.collectAsStateWithLifecycle()
    val loc by vm.localityName.collectAsStateWithLifecycle()
    var locDialog by remember { mutableStateOf(false) }
    var checkMsg by remember { mutableStateOf<String?>(null) }
    var update by remember { mutableStateOf<Updater.Info?>(null) }
    val scope = rememberCoroutineScope()
    val household by vm.syncRepo.collectAsStateWithLifecycle()
    var leaveDialog by remember { mutableStateOf(false) }

    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { ScreenTitle("Přehled", "Co kupujeme a nastavení") }
        item { SectionTitle("Hlídané") }
        item { WatchSection(vm, deals) }
        item { SectionTitle("Co kupujeme") }
        if (habits.isEmpty()) item {
            Column(Modifier.fillMaxWidth().clip(CardShape).background(cs.surfaceContainerLow).padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Star, null, tint = LocalExtra.current.star)
                    Spacer(Modifier.width(8.dp))
                    Text("Aplikace se učí z nákupů", style = MaterialTheme.typography.titleSmall)
                }
                Text("Po nákupu odškrtni položky v košíku a dej „Nakoupeno“. Časem tu uvidíš, co a jak často kupujete, kdy to asi dojde a jestli je to zrovna v akci.",
                    style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            }
        }
        items(habits, key = { it.groupKey }) { h -> HabitCard(h, deals.filter { d -> matches(h, d) }.minByOrNull { it.price }) }

        item { SectionTitle("Nastavení") }
        item {
            Column(Modifier.fillMaxWidth().clip(CardShape).background(cs.surfaceContainerLow)) {
                SettingRow(Icons.Filled.LocationOn, "Lokalita pro akce", loc) { locDialog = true }
                if (household != null) {
                    HorizontalDivider(Modifier.padding(start = 60.dp), color = cs.outlineVariant)
                    SettingRow(Icons.Filled.Person, "Společný košík", "Propojeno s $household · klepnutím odpojíš") { leaveDialog = true }
                }
                HorizontalDivider(Modifier.padding(start = 60.dp), color = cs.outlineVariant)
                SettingRow(Icons.AutoMirrored.Filled.Send, "Pozvat", "Poslat aplikaci dalšímu členovi domácnosti") {
                    ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain")
                        .putExtra(Intent.EXTRA_TEXT, Updater.inviteText()), "Pozvat do Akcomatu"))
                }
                HorizontalDivider(Modifier.padding(start = 60.dp), color = cs.outlineVariant)
                SettingRow(Icons.Filled.Info, "Černá skříňka", "Záznam chyb – klepni a pošli ho vývojáři") { shareBlackBox(ctx) }
                HorizontalDivider(Modifier.padding(start = 60.dp), color = cs.outlineVariant)
                SettingRow(Icons.Filled.Refresh, "Akcomat ver.${Updater.installedName(ctx)}", checkMsg ?: "Zkontrolovat aktualizace") {
                    scope.launch {
                        checkMsg = "Hledám novou verzi…"
                        update = Updater.check(ctx)
                        checkMsg = if (update == null) "Máš nejnovější verzi" else "Je k dispozici nová verze"
                    }
                }
            }
        }
        update?.let { u -> item { UpdatePanel(u) } }
        item {
            Text("Data o akcích: Kupi.cz (Lidl, Kaufland, Penny a další) a Rohlik.cz. Ceny se mohou lišit podle prodejny.",
                style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp, start = 4.dp))
        }
    }
    if (locDialog) LocalityDialog(vm) { locDialog = false }
    if (leaveDialog) AlertDialog(
        onDismissRequest = { leaveDialog = false },
        title = { Text("Odpojit společný košík?") },
        text = { Text("Košík a historie ti zůstanou v telefonu, ale přestanou se synchronizovat. Token se z telefonu smaže.") },
        confirmButton = { TextButton(onClick = { vm.leaveSync(); leaveDialog = false }) { Text("Odpojit") } },
        dismissButton = { TextButton(onClick = { leaveDialog = false }) { Text("Zrušit") } }
    )
}

@Composable
private fun WatchSection(vm: MainViewModel, deals: List<Deal>) {
    val ctx = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val watches by vm.watches.collectAsStateWithLifecycle()
    var word by remember { mutableStateOf("") }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val now = System.currentTimeMillis()
    Column(Modifier.fillMaxWidth().clip(CardShape).background(cs.surfaceContainerLow).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Až bude hlídaný výrobek v akci, přijde upozornění (kontrola probíhá dvakrát denně). Výrobek přidáš v detailu akce, nebo tu napiš slovo.",
            style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(value = word, onValueChange = { word = it }, singleLine = true, placeholder = { Text("např. máslo, Pilsner, Jar") },
                shape = RoundedCornerShape(14.dp), modifier = Modifier.weight(1f))
            TextButton(enabled = normalize(word).length >= 3, onClick = {
                vm.watchKeyword(word); word = ""
                if (Build.VERSION.SDK_INT >= 33 && !Notifier.canNotify(ctx)) permLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }) { Text("Hlídat") }
        }
        watches.forEach { w ->
            val hit = deals.filter { d -> (d.validTo == null || d.validTo >= now) && Repository.matchesWatch(w, d) }.minByOrNull { it.price }
            HorizontalDivider(color = cs.outlineVariant)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Notifications, null, tint = cs.tertiary, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(if (w.keyword) "„${w.name}“" else w.name, style = MaterialTheme.typography.titleSmall)
                    if (hit != null) Text("Teď v akci: ${shopLabel(hit.shop)} ${kc(hit.price)}", style = MaterialTheme.typography.bodySmall, color = LocalExtra.current.saving)
                    else Text("Zatím není v akci", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                }
                TextButton(onClick = { vm.unwatch(w.key) }) { Text("Zrušit") }
            }
        }
    }
}

@Composable
private fun SettingRow(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(32.dp).clip(CircleShape).background(cs.primaryContainer), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = cs.onPrimaryContainer, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = cs.onSurfaceVariant)
    }
}

private fun matches(h: Habit, d: Deal): Boolean =
    d.groupId == h.groupKey || (h.groupKey.startsWith("name-") && h.groupKey.length > 7 && normalize(d.name).contains(h.groupKey.removePrefix("name-")))

@Composable
private fun HabitCard(h: Habit, deal: Deal?) {
    val cs = MaterialTheme.colorScheme
    val x = LocalExtra.current
    Column(Modifier.fillMaxWidth().clip(CardShape).background(cs.surfaceContainerLow).padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(h.name, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            if (h.due) Tag("brzy dojde", x.warning)
        }
        val freq = h.intervalDays?.let { "zhruba každých ${Math.round(it)} dní" } ?: "zatím jednou"
        Text("Koupeno ${h.count}×, $freq · naposledy před ${h.daysSinceLast} dny" +
            (h.avgPrice?.let { " · průměrně ${kc(Math.round(it * 10) / 10.0)}" } ?: ""),
            style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
        h.intervalDays?.let { iv ->
            LinearProgressIndicator(
                progress = { (h.daysSinceLast / iv).toFloat().coerceIn(0f, 1f) },
                color = if (h.due) x.warning else cs.primary, trackColor = cs.surfaceContainerHighest,
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp))
            )
        }
        deal?.let {
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(x.saving.copy(alpha = 0.12f)).padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text("Teď v akci", style = MaterialTheme.typography.labelMedium, color = x.saving)
                Spacer(Modifier.width(8.dp))
                ShopBadge(it.shop)
                Spacer(Modifier.weight(1f))
                Text(kc(it.price), fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold, fontSize = 17.sp)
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
                OutlinedTextField(value = q, onValueChange = { q = it }, singleLine = true, placeholder = { Text("Město, např. Mohelnice") },
                    shape = RoundedCornerShape(14.dp))
                results.take(6).forEach { l ->
                    Text(l.name, style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.fillMaxWidth().clickable { vm.setLocality(l); onClose() }.padding(vertical = 12.dp))
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Zavřít") } },
        dismissButton = { TextButton(onClick = { vm.setLocality(Locality.MOHELNICE); onClose() }) { Text("Mohelnice") } }
    )
}
