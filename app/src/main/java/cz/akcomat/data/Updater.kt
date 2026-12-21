package cz.akcomat.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import cz.akcomat.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** Aktualizace z GitHub Release s pevným tagem „Latest&Greatest“ (veřejný repozitář, bez tokenu). */
object Updater {
    const val TAG = "Latest&Greatest"
    private const val TAG_URL = "Latest%26Greatest"

    data class Info(val versionCode: Int, val versionName: String, val apkUrl: String, val notes: String)

    val repo: String get() = BuildConfig.UPDATE_REPO
    val releasePage: String get() = "https://github.com/$repo/releases/tag/$TAG_URL"
    val apkLink: String get() = "https://github.com/$repo/releases/download/$TAG_URL/Akcomat.apk"

    fun installedCode(ctx: Context): Long {
        val pi = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
        return if (Build.VERSION.SDK_INT >= 28) pi.longVersionCode else @Suppress("DEPRECATION") pi.versionCode.toLong()
    }

    fun installedName(ctx: Context): String = ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "?"

    private fun open(url: String, accept: String) = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 8000; readTimeout = 30000; useCaches = false
        instanceFollowRedirects = false
        setRequestProperty("Accept", accept)
        setRequestProperty("User-Agent", "Akcomat")
    }

    /** Novější verze, nebo null. */
    suspend fun check(ctx: Context): Info? = withContext(Dispatchers.IO) {
        runCatching {
            val c = open("https://api.github.com/repos/$repo/releases/tags/$TAG_URL", "application/vnd.github+json")
            if (c.responseCode != 200) return@runCatching null
            val j = c.inputStream.bufferedReader().use { JSONObject(it.readText()) }
            val body = j.optString("body")
            val code = Regex("versionCode:\\s*(\\d+)").find(body)?.groupValues?.get(1)?.toInt() ?: return@runCatching null
            val assets = j.getJSONArray("assets")
            val apk = (0 until assets.length()).map { assets.getJSONObject(it) }
                .firstOrNull { it.getString("name").endsWith(".apk") } ?: return@runCatching null
            Info(code, j.optString("name"), apk.getString("browser_download_url"), body.lines().drop(1).filterNot { it.startsWith("versionCode:") }.joinToString("\n").trim())
        }.getOrNull()?.takeIf { it.versionCode > installedCode(ctx) }
    }

    suspend fun download(ctx: Context, info: Info, progress: (Int) -> Unit): File = withContext(Dispatchers.IO) {
        val dir = File(ctx.cacheDir, "update").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val f = File(dir, "Akcomat-${info.versionCode}.apk")
        var c = open(info.apkUrl, "application/octet-stream")
        var hops = 0
        while (c.responseCode in 300..399 && hops++ < 6) {
            val loc = c.getHeaderField("Location") ?: break
            c = open(loc, "application/octet-stream")
        }
        if (c.responseCode != 200) error("HTTP ${c.responseCode}")
        val total = c.contentLengthLong
        c.inputStream.use { input ->
            f.outputStream().use { out ->
                val buf = ByteArray(64 * 1024)
                var done = 0L
                while (true) {
                    val n = input.read(buf); if (n < 0) break
                    out.write(buf, 0, n); done += n
                    if (total > 0) progress((done * 100 / total).toInt())
                }
            }
        }
        f
    }

    /** True = otevřena instalace; false = nejdřív je potřeba povolit instalaci z této aplikace. */
    fun install(ctx: Context, apk: File): Boolean {
        if (!ctx.packageManager.canRequestPackageInstalls()) {
            ctx.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + ctx.packageName))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            return false
        }
        val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", apk)
        ctx.startActivity(
            Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        return true
    }

    fun inviteText(): String = """
        Ahoj, zkus aplikaci Akcomat – akce z letáků Lidl, Kaufland, Penny a Rohlík na jednom místě, s hodnocením, jestli je sleva opravdu výhodná, a s nákupním seznamem.

        Stáhni si ji tady: $apkLink

        Po stažení otevři soubor Akcomat.apk. Telefon se zeptá, jestli povolit „Instalovat neznámé aplikace“ – povol to pro prohlížeč (nebo Soubory) a dej Instalovat. Další aktualizace pak aplikace nabídne sama.
    """.trimIndent()
}
