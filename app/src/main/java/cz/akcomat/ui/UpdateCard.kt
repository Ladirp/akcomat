package cz.akcomat.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import cz.akcomat.data.Updater
import kotlinx.coroutines.launch
import java.io.File

/** Po spuštění zkontroluje novou verzi na GitHubu a nabídne „Aktualizovat“. */
@Composable
fun UpdateCard() {
    val ctx = LocalContext.current
    var info by remember { mutableStateOf<Updater.Info?>(null) }
    LaunchedEffect(Unit) { info = Updater.check(ctx) }
    info?.let { UpdatePanel(it) }
}

@Composable
fun UpdatePanel(i: Updater.Info) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var progress by remember { mutableStateOf<Int?>(null) }
    var file by remember { mutableStateOf<File?>(null) }
    Card(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        shape = CardShape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
    ) {
        Column(Modifier.padding(16.dp)) {
            Text("Nová verze aplikace: ${i.versionName.removePrefix("Akcomat ").trim()}", fontWeight = FontWeight.Bold)
            if (i.notes.isNotBlank()) Text(i.notes, style = MaterialTheme.typography.bodySmall)
            Button(enabled = progress == null, modifier = Modifier.padding(top = 8.dp), onClick = {
                scope.launch {
                    val f = file ?: runCatching {
                        progress = 0
                        Updater.download(ctx, i) { progress = it }
                    }.getOrNull().also { progress = null }
                    if (f == null) {
                        Toast.makeText(ctx, "Stažení se nepovedlo, zkus to znovu", Toast.LENGTH_LONG).show(); return@launch
                    }
                    file = f
                    if (!Updater.install(ctx, f)) {
                        Toast.makeText(ctx, "Povol instalaci pro Akcomat a klepni znovu na Aktualizovat", Toast.LENGTH_LONG).show()
                    }
                }
            }) { Text(progress?.let { "Stahuji… $it %" } ?: "Aktualizovat") }
        }
    }
}
