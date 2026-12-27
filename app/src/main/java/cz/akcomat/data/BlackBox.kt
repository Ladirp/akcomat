package cz.akcomat.data

import android.content.Context
import android.os.Build
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Černá skříňka: zapisuje průběh stahování a chyby do souboru v telefonu.
 * Neobsahuje osobní data (jen adresy stránek, kódy odpovědí, chyby). Odesílá ji uživatel sám přes Sdílet.
 */
object BlackBox {
    private const val MAX = 256 * 1024
    private var file: File? = null
    private val fmt = SimpleDateFormat("dd.MM. HH:mm:ss", Locale.US)

    fun init(ctx: Context) {
        if (file != null) return
        file = File(ctx.filesDir, "blackbox.log")
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            log("PÁD", "${t.name}: ${e.stackTraceToString().take(3000)}")
            prev?.uncaughtException(t, e)
        }
    }

    @Synchronized
    fun log(tag: String, msg: String) {
        val f = file ?: return
        runCatching {
            if (f.length() > MAX) {
                val keep = f.readText().takeLast(MAX / 2)
                f.writeText(keep)
            }
            f.appendText("${fmt.format(Date())} [$tag] $msg\n")
        }
    }

    fun error(tag: String, msg: String, e: Throwable? = null) =
        log(tag, msg + (e?.let { " | ${it.javaClass.simpleName}: ${it.message}" } ?: ""))

    @Synchronized
    fun clear() { runCatching { file?.writeText("") } }

    /** Text k odeslání: hlavička se zařízením a verzí + posledních ~400 řádků. */
    fun report(ctx: Context): String {
        val lines = runCatching { file?.readLines().orEmpty() }.getOrDefault(emptyList()).takeLast(400)
        return buildString {
            appendLine("Akcomat – černá skříňka")
            appendLine("Verze: ver.${Updater.installedName(ctx)} (${Updater.installedCode(ctx)})")
            appendLine("Zařízení: ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            appendLine("Čas: ${fmt.format(Date())}")
            appendLine("---")
            lines.forEach { appendLine(it) }
        }
    }
}
