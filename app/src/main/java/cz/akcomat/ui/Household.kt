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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cz.akcomat.data.HouseholdSync
import cz.akcomat.data.Updater

fun shareHouseholdLink(ctx: Context, link: String) {
    val text = """
        Pojď se mnou sdílet nákupní košík v Akcomatu – co přidám já, uvidíš hned u sebe, a naopak.

        Připojit se: $link

        Pokud aplikaci ještě nemáš, stáhni si ji tady: ${Updater.apkLink}
        (při instalaci povol „Instalovat neznámé aplikace“), a pak znovu otevři odkaz výše.
    """.trimIndent()
    ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "Pozvat do společného košíku"))
}

/** Karta v košíku: založit / pozvat / stav synchronizace. */
@Composable
fun HouseholdCard(vm: MainViewModel) {
    val ctx = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val status by vm.syncStatus.collectAsStateWithLifecycle()
    var joinDialog by remember { mutableStateOf(false) }
    if (status == HouseholdSync.Status.UNAVAILABLE) return

    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(CardShape).background(cs.surfaceContainerLow).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (status == HouseholdSync.Status.OFF) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(36.dp).clip(CircleShape).background(cs.tertiaryContainer), contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Person, null, tint = cs.onTertiaryContainer, modifier = Modifier.size(20.dp))
                }
                Spacer(Modifier.width(12.dp))
                Column {
                    Text("Nakupujete ve dvou?", style = MaterialTheme.typography.titleSmall)
                    Text("Sdílej košík s partnerem – oba uvidíte stejný seznam naživo.", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    vm.createHousehold { link ->
                        if (link != null) shareHouseholdLink(ctx, link)
                        else Toast.makeText(ctx, "Společný košík se nepodařilo založit", Toast.LENGTH_LONG).show()
                    }
                }, shape = RoundedCornerShape(12.dp)) { Text("Sdílet košík") }
                OutlinedButton(onClick = { joinDialog = true }, shape = RoundedCornerShape(12.dp)) { Text("Mám odkaz") }
            }
        } else {
            val (color, label) = when (status) {
                HouseholdSync.Status.LIVE -> LocalExtra.current.saving to "Společný košík · naživo"
                HouseholdSync.Status.CONNECTING -> cs.secondary to "Společný košík · připojuji…"
                else -> cs.error to "Společný košík · bez spojení (změny se pošlou později)"
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(color))
                Spacer(Modifier.width(8.dp))
                Text(label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                TextButton(onClick = { vm.inviteLink()?.let { shareHouseholdLink(ctx, it) } }) { Text("Pozvat") }
            }
        }
    }
    if (joinDialog) JoinDialog(vm, initial = "") { joinDialog = false }
}

@Composable
fun JoinDialog(vm: MainViewModel, initial: String, onClose: () -> Unit) {
    val ctx = LocalContext.current
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Připojit se ke společnému košíku") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Tvoje současné položky v košíku se přidají ke společným.", style = MaterialTheme.typography.bodySmall)
                if (initial.isBlank()) OutlinedTextField(value = text, onValueChange = { text = it }, placeholder = { Text("Vlož odkaz od partnera") },
                    shape = RoundedCornerShape(14.dp))
            }
        },
        confirmButton = {
            TextButton(enabled = HouseholdSync.parseId(text) != null, onClick = {
                if (!vm.syncAvailable) {
                    Toast.makeText(ctx, "Společný košík v této verzi ještě není zapnutý", Toast.LENGTH_LONG).show()
                } else vm.joinHousehold(text) { ok ->
                    Toast.makeText(ctx, if (ok) "Připojeno ke společnému košíku" else "Odkaz není platný", Toast.LENGTH_LONG).show()
                }
                onClose()
            }) { Text("Připojit") }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Zrušit") } }
    )
}

fun shareBlackBox(ctx: Context) {
    val text = cz.akcomat.data.BlackBox.report(ctx)
    val stamp = java.text.SimpleDateFormat("yyyy-MM-dd_HH-mm", java.util.Locale.US).format(java.util.Date())
    val dir = java.io.File(ctx.cacheDir, "blackbox").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
    val f = java.io.File(dir, "akcomat-zaznam-$stamp.txt").apply { writeText(text) }
    val uri = androidx.core.content.FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
    val send = Intent(Intent.ACTION_SEND).setType("text/plain")
        .putExtra(Intent.EXTRA_STREAM, uri)
        .putExtra(Intent.EXTRA_SUBJECT, "Akcomat – černá skříňka")
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    ctx.startActivity(Intent.createChooser(send, "Poslat záznam černé skříňky (TXT)"))
}
