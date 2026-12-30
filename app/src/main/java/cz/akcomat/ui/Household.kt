package cz.akcomat.ui

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cz.akcomat.data.BlackBox
import cz.akcomat.data.GitSync
import cz.akcomat.data.Updater
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Pozvánka pro partnera: obsahuje kód s přístupem ke košíku – posílat jen svým lidem. */
fun shareInvite(ctx: Context, code: String) {
    val text = """
        Pojď se mnou sdílet nákupní košík v Akcomatu.

        1) Pokud aplikaci nemáš, stáhni ji: ${Updater.apkLink}
           (při instalaci povol „Instalovat neznámé aplikace“)
        2) V aplikaci otevři Košík → „Mám kód od partnera“ a vlož celý tento kód:

        $code

        Kód je soukromý klíč k našemu košíku – neposílej ho nikomu dalšímu.
    """.trimIndent()
    ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "Pozvat do společného košíku"))
}

/** Karta v košíku: propojení / pozvání / stav synchronizace. */
@Composable
fun HouseholdCard(vm: MainViewModel) {
    val ctx = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val status by vm.syncStatus.collectAsStateWithLifecycle()
    val repo by vm.syncRepo.collectAsStateWithLifecycle()
    val last by vm.lastSync.collectAsStateWithLifecycle()
    val err by vm.syncError.collectAsStateWithLifecycle()
    var setup by remember { mutableStateOf(false) }
    var join by remember { mutableStateOf(false) }

    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(CardShape).background(cs.surfaceContainerLow).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (repo == null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(36.dp).clip(CircleShape).background(cs.tertiaryContainer), contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Person, null, tint = cs.onTertiaryContainer, modifier = Modifier.size(20.dp))
                }
                Spacer(Modifier.width(12.dp))
                Column {
                    Text("Nakupujete ve dvou?", style = MaterialTheme.typography.titleSmall)
                    Text("Sdílej košík s partnerem – při každém otevření aplikace uvidíte stejný seznam.",
                        style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { setup = true }, shape = RoundedCornerShape(12.dp)) { Text("Sdílet košík") }
                OutlinedButton(onClick = { join = true }, shape = RoundedCornerShape(12.dp)) { Text("Mám kód od partnera") }
            }
        } else {
            val (color, label) = when (status) {
                GitSync.Status.SYNCING -> cs.secondary to "Společný košík · synchronizuji…"
                GitSync.Status.ERROR -> cs.error to "Společný košík · chyba synchronizace"
                else -> LocalExtra.current.saving to ("Společný košík · " + if (last > 0) "aktualizováno " + ago(last) else "propojeno")
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (status == GitSync.Status.SYNCING) CircularProgressIndicator(Modifier.size(10.dp), strokeWidth = 2.dp)
                else Box(Modifier.size(10.dp).clip(CircleShape).background(color))
                Spacer(Modifier.width(8.dp))
                Text(label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                IconButton(onClick = { vm.syncNow() }) { Icon(Icons.Filled.Refresh, "Synchronizovat teď") }
                TextButton(onClick = { vm.inviteCode()?.let { shareInvite(ctx, it) } }) { Text("Pozvat") }
            }
            if (status == GitSync.Status.ERROR && err != null) {
                Text(err.orEmpty(), style = MaterialTheme.typography.bodySmall, color = cs.error)
            }
        }
    }
    if (setup) SetupDialog(vm) { setup = false }
    if (join) JoinDialog(vm) { join = false }
}

@Composable
private fun SetupDialog(vm: MainViewModel, onClose: () -> Unit) {
    val ctx = LocalContext.current
    var repo by remember { mutableStateOf("") }
    var token by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = { if (!busy) onClose() },
        title = { Text("Sdílet košík přes GitHub") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Zadej svůj soukromý repozitář pro košík a přístupový token (fine-grained, Contents: Read and write). Token zůstane jen v tomto telefonu.",
                    style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(value = repo, onValueChange = { repo = it }, singleLine = true, label = { Text("Repozitář") },
                    placeholder = { Text("jmeno/akcomat-kosik") }, shape = RoundedCornerShape(14.dp))
                OutlinedTextField(value = token, onValueChange = { token = it }, singleLine = true, label = { Text("Token") },
                    placeholder = { Text("github_pat_…") }, visualTransformation = PasswordVisualTransformation(), shape = RoundedCornerShape(14.dp))
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            TextButton(enabled = !busy && repo.isNotBlank() && token.isNotBlank(), onClick = {
                busy = true; error = null
                vm.configureSync(repo, token) { e ->
                    busy = false
                    if (e == null) {
                        Toast.makeText(ctx, "Košík je propojený. Teď pozvi partnera.", Toast.LENGTH_LONG).show()
                        onClose()
                        vm.inviteCode()?.let { shareInvite(ctx, it) }
                    } else error = e
                }
            }) { Text(if (busy) "Ověřuji…" else "Propojit") }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = onClose) { Text("Zrušit") } }
    )
}

@Composable
fun JoinDialog(vm: MainViewModel, onClose: () -> Unit) {
    val ctx = LocalContext.current
    var text by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = { if (!busy) onClose() },
        title = { Text("Připojit se ke společnému košíku") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Vlož kód od partnera (stačí vložit celou zprávu). Tvoje současné položky v košíku se přidají ke společným.",
                    style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(value = text, onValueChange = { text = it }, placeholder = { Text("AKCOMAT-…") },
                    shape = RoundedCornerShape(14.dp), maxLines = 4)
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            TextButton(enabled = !busy && GitSync.parseInvite(text) != null, onClick = {
                busy = true; error = null
                vm.joinSync(text) { e ->
                    busy = false
                    if (e == null) { Toast.makeText(ctx, "Připojeno ke společnému košíku", Toast.LENGTH_LONG).show(); onClose() }
                    else error = e
                }
            }) { Text(if (busy) "Připojuji…" else "Připojit") }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = onClose) { Text("Zrušit") } }
    )
}

fun shareBlackBox(ctx: Context) {
    val text = BlackBox.report(ctx)
    val stamp = SimpleDateFormat("yyyy-MM-dd_HH-mm", Locale.US).format(Date())
    val dir = File(ctx.cacheDir, "blackbox").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
    val f = File(dir, "akcomat-zaznam-$stamp.txt").apply { writeText(text) }
    val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
    val send = Intent(Intent.ACTION_SEND).setType("text/plain")
        .putExtra(Intent.EXTRA_STREAM, uri)
        .putExtra(Intent.EXTRA_SUBJECT, "Akcomat – černá skříňka")
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    ctx.startActivity(Intent.createChooser(send, "Poslat záznam černé skříňky (TXT)"))
}
