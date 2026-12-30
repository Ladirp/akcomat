package cz.akcomat.data

import android.content.Context
import android.util.Base64
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Společný košík přes soukromý GitHub repozitář: soubor kosik.json.
 * Stáhne se při otevření / návratu do aplikace, nahraje se chvíli po každé změně a při odchodu.
 * Změny z více telefonů se slučují po položkách (novější změna vyhrává, smazání se přenáší).
 * Token se ukládá jen v telefonu.
 */
class GitSync private constructor(ctx: Context) {
    enum class Status { OFF, SYNCING, OK, ERROR }

    private val db = AppDb.get(ctx)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    private var pushJob: Job? = null

    private val _status = MutableStateFlow(Status.OFF)
    val status: StateFlow<Status> = _status
    private val _repo = MutableStateFlow<String?>(null)
    /** Propojený repozitář (vlastník/název), nebo null. */
    val repo: StateFlow<String?> = _repo
    private val _lastSync = MutableStateFlow(0L)
    val lastSync: StateFlow<Long> = _lastSync
    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError

    @Volatile private var token: String? = null
    @Volatile private var inited = false

    suspend fun init() {
        inited = true
        val r = db.meta().get(K_REPO)?.takeIf { it.isNotBlank() }
        token = db.meta().get(K_TOKEN)?.takeIf { it.isNotBlank() }
        _repo.value = if (token != null) r else null
        _status.value = if (_repo.value != null) Status.OK else Status.OFF
    }

    /** Ověří přístup a propojí. Vrací null = OK, jinak text chyby. */
    suspend fun configure(repoName: String, tok: String): String? = withContext(Dispatchers.IO) {
        val r = repoName.trim().removePrefix("https://github.com/").trim('/')
        val t = tok.trim()
        if (!r.matches(Regex("[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+"))) return@withContext "Repozitář zadej ve tvaru jmeno/akcomat-kosik"
        if (t.length < 20) return@withContext "Token je moc krátký – zkopíruj ho celý"
        val (code, body) = runCatching { http("GET", "https://api.github.com/repos/$r", t, null) }.getOrElse {
            return@withContext "Nepodařilo se spojit s GitHubem (${it.message})"
        }
        when (code) {
            200 -> {}
            401 -> return@withContext "Token není platný (GitHub odpověděl 401)"
            403, 404 -> return@withContext "Token nemá přístup k repozitáři $r"
            else -> return@withContext "GitHub odpověděl $code"
        }
        if (runCatching { JSONObject(body).optBoolean("private", false) }.getOrDefault(false).not()) {
            return@withContext "Repozitář $r není soukromý – košík by viděl kdokoli. Nastav ho jako Private."
        }
        db.meta().put(Meta(K_REPO, r))
        db.meta().put(Meta(K_TOKEN, t))
        token = t
        _repo.value = r
        BlackBox.log("SYNC", "Propojeno s $r")
        sync()
        null
    }

    /** Připojení partnera kódem z pozvánky. */
    suspend fun join(code: String): String? {
        val (r, t) = parseInvite(code) ?: return "Kód není platný – zkopíruj celou zprávu nebo jen řádek s AKCOMAT-"
        return configure(r, t)
    }

    suspend fun leave() {
        pushJob?.cancel()
        db.meta().put(Meta(K_REPO, ""))
        db.meta().put(Meta(K_TOKEN, ""))
        token = null
        _repo.value = null
        _status.value = Status.OFF
        BlackBox.log("SYNC", "Odpojeno")
    }

    fun inviteCode(): String? {
        val r = _repo.value ?: return null
        val t = token ?: return null
        val json = JSONObject().put("r", r).put("t", t).toString()
        return "AKCOMAT-" + Base64.encodeToString(json.toByteArray(), Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }

    // ---- Spouštěče ----

    /** Po změně v košíku: nahrát za chvíli (víc změn najednou = jeden zápis). */
    fun changed() {
        if (_repo.value == null) return
        pushJob?.cancel()
        pushJob = scope.launch { delay(2500); sync() }
    }

    /** Otevření aplikace / návrat do ní: stáhnout aktuální košík. */
    fun onForeground() { scope.launch { if (!inited) init(); if (_repo.value != null) sync() } }

    /** Odchod z aplikace – nahrát hned. */
    fun onBackground() {
        if (_repo.value == null) return
        pushJob?.cancel()
        scope.launch { sync() }
    }

    fun syncNow() { if (_repo.value != null) scope.launch { sync() } }

    // ---- Vlastní synchronizace ----

    suspend fun sync() = mutex.withLock {
        val r = _repo.value ?: return@withLock
        val t = token ?: return@withLock
        _status.value = Status.SYNCING
        try {
            repeat(3) { attempt ->
                val url = "https://api.github.com/repos/$r/contents/$FILE"
                val (code, body) = http("GET", url, t, null)
                val remote: JSONObject?
                val sha: String?
                when (code) {
                    200 -> {
                        val j = JSONObject(body)
                        sha = j.getString("sha")
                        remote = JSONObject(String(Base64.decode(j.getString("content"), Base64.DEFAULT)))
                    }
                    404 -> { sha = null; remote = null }
                    else -> error("Stažení košíku: GitHub odpověděl $code")
                }
                db.tombstones().prune(System.currentTimeMillis() - KEEP_DELETED)
                val local = localState()
                val merged = merge(local, remote)
                // Do databáze zapisovat jen když se z druhého telefonu opravdu něco změnilo.
                if (!sameContent(local, merged)) applyLocal(merged)
                if (remote == null || !sameContent(remote, merged)) {
                    merged.put("updatedAt", System.currentTimeMillis())
                    val put = JSONObject()
                        .put("message", "Košík – změna z telefonu")
                        .put("content", Base64.encodeToString(merged.toString(1).toByteArray(), Base64.NO_WRAP))
                    if (sha != null) put.put("sha", sha)
                    val (pc, pb) = http("PUT", url, t, put.toString())
                    if (pc == 409 || pc == 422) {
                        BlackBox.log("SYNC", "Souběžná změna (pokus ${attempt + 1}), slučuji znovu")
                        return@repeat
                    }
                    if (pc !in 200..201) error("Uložení košíku: GitHub odpověděl $pc ${pb.take(120)}")
                }
                _lastSync.value = System.currentTimeMillis()
                _lastError.value = null
                _status.value = Status.OK
                return@withLock
            }
            error("Košík se nepodařilo uložit kvůli souběžným změnám")
        } catch (e: Exception) {
            BlackBox.error("SYNC", "Synchronizace selhala", e)
            _lastError.value = e.message
            _status.value = Status.ERROR
        }
    }

    private suspend fun localState(): JSONObject {
        val basket = JSONObject()
        db.basket().snapshot().forEach { basket.put(it.uid, it.toJson()) }
        val purchases = JSONObject()
        db.purchases().snapshot().forEach { purchases.put(it.uid, it.toJson()) }
        val deleted = JSONObject()
        db.tombstones().all().forEach { deleted.put(it.uid, it.at) }
        return JSONObject().put("v", 1).put("basket", basket).put("purchases", purchases).put("deleted", deleted)
    }

    private suspend fun applyLocal(m: JSONObject) {
        val b = m.getJSONObject("basket")
        db.basket().replaceAll(b.keys().asSequence().mapNotNull { basketFrom(it, b.getJSONObject(it)) }.toList())
        val p = m.getJSONObject("purchases")
        db.purchases().replaceAll(p.keys().asSequence().mapNotNull { purchaseFrom(it, p.getJSONObject(it)) }.toList())
        val d = m.getJSONObject("deleted")
        db.tombstones().put(d.keys().asSequence().map { Tombstone(it, d.getLong(it)) }.toList())
    }

    companion object {
        private const val FILE = "kosik.json"
        private const val K_REPO = "gitRepo"
        private const val K_TOKEN = "gitToken"
        private const val KEEP_DELETED = 60 * 86_400_000L

        @Volatile private var inst: GitSync? = null
        fun get(ctx: Context): GitSync = inst ?: synchronized(this) { inst ?: GitSync(ctx.applicationContext).also { inst = it } }

        private fun http(method: String, url: String, token: String, body: String?): Pair<Int, String> {
            val c = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = 10_000; readTimeout = 20_000; useCaches = false
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
                setRequestProperty("Authorization", "Bearer $token")
                setRequestProperty("User-Agent", "Akcomat")
                if (body != null) {
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json")
                    outputStream.use { it.write(body.toByteArray()) }
                }
            }
            val code = c.responseCode
            val text = runCatching { (if (code < 400) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() } }.getOrNull().orEmpty()
            return code to text
        }

        fun parseInvite(s: String): Pair<String, String>? {
            val m = Regex("AKCOMAT-([A-Za-z0-9_-]+)").find(s) ?: return null
            return runCatching {
                val j = JSONObject(String(Base64.decode(m.groupValues[1], Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)))
                j.getString("r") to j.getString("t")
            }.getOrNull()
        }

        /** Sloučí dva stavy: novější změna položky vyhrává, smazané položky zmizí. */
        fun merge(a: JSONObject, b: JSONObject?): JSONObject {
            if (b == null) return JSONObject(a.toString())
            // Záznamy o smazání starší než 60 dní se zahodí (i ze sdíleného souboru), ať soubor neroste.
            val cutoff = System.currentTimeMillis() - KEEP_DELETED
            val deleted = JSONObject()
            for (src in listOf(a, b)) {
                val d = src.optJSONObject("deleted") ?: continue
                d.keys().forEach { k ->
                    val at = d.optLong(k, 0)
                    if (at >= cutoff) deleted.put(k, maxOf(deleted.optLong(k, 0), at))
                }
            }
            fun mergeMap(name: String, stamp: (JSONObject) -> Long): JSONObject {
                val out = JSONObject()
                for (src in listOf(a, b)) {
                    val m = src.optJSONObject(name) ?: continue
                    m.keys().forEach { k ->
                        val item = m.getJSONObject(k)
                        val cur = out.optJSONObject(k)
                        if (cur == null || stamp(item) > stamp(cur)) out.put(k, item)
                    }
                }
                val keys = out.keys().asSequence().toList()
                keys.forEach { k -> if (deleted.has(k) && deleted.getLong(k) >= stamp(out.getJSONObject(k))) out.remove(k) }
                return out
            }
            return JSONObject().put("v", 1)
                .put("basket", mergeMap("basket") { it.optLong("updatedAt", it.optLong("addedAt", 0)) })
                .put("purchases", mergeMap("purchases") { it.optLong("date", 0) })
                .put("deleted", deleted)
        }

        private fun sameContent(a: JSONObject, b: JSONObject): Boolean {
            fun strip(j: JSONObject) = JSONObject(j.toString()).apply { remove("updatedAt") }
            return canonical(strip(a)) == canonical(strip(b))
        }

        private fun canonical(v: Any?): String = when (v) {
            is JSONObject -> v.keys().asSequence().sorted().joinToString(",", "{", "}") { "\"$it\":" + canonical(v.get(it)) }
            is org.json.JSONArray -> (0 until v.length()).joinToString(",", "[", "]") { canonical(v.get(it)) }
            is Number -> v.toDouble().toString()
            null, JSONObject.NULL -> "null"
            else -> JSONObject.quote(v.toString())
        }

        private fun BasketItem.toJson(): JSONObject = JSONObject()
            .put("dealId", dealId ?: JSONObject.NULL).put("groupKey", groupKey).put("name", name).put("amount", amount)
            .put("shop", shop).put("price", price ?: JSONObject.NULL).put("validTo", validTo ?: JSONObject.NULL)
            .put("originalPrice", originalPrice ?: JSONObject.NULL).put("qty", qty).put("checked", checked)
            .put("addedAt", addedAt).put("updatedAt", updatedAt)

        private fun Purchase.toJson(): JSONObject = JSONObject()
            .put("groupKey", groupKey).put("name", name).put("shop", shop).put("price", price ?: JSONObject.NULL)
            .put("qty", qty).put("date", date)

        private fun JSONObject.strOrNull(k: String) = if (isNull(k)) null else optString(k).takeIf { it.isNotEmpty() }
        private fun JSONObject.dblOrNull(k: String) = if (isNull(k) || !has(k)) null else optDouble(k).takeIf { !it.isNaN() }
        private fun JSONObject.longOrNull(k: String) = if (isNull(k) || !has(k)) null else optLong(k)

        private fun basketFrom(uid: String, j: JSONObject): BasketItem? {
            val name = j.strOrNull("name") ?: return null
            return BasketItem(
                uid = uid, dealId = j.strOrNull("dealId"), groupKey = j.strOrNull("groupKey") ?: ("name-" + normalize(name)),
                name = name, amount = j.optString("amount"), shop = j.strOrNull("shop") ?: "Kdekoli",
                price = j.dblOrNull("price"), validTo = j.longOrNull("validTo"), originalPrice = j.dblOrNull("originalPrice"),
                qty = j.optInt("qty", 1), checked = j.optBoolean("checked", false),
                addedAt = j.optLong("addedAt", 0), updatedAt = j.optLong("updatedAt", j.optLong("addedAt", 0)),
            )
        }

        private fun purchaseFrom(uid: String, j: JSONObject): Purchase? {
            val name = j.strOrNull("name") ?: return null
            return Purchase(
                uid = uid, groupKey = j.strOrNull("groupKey") ?: ("name-" + normalize(name)), name = name,
                shop = j.optString("shop"), price = j.dblOrNull("price"), qty = j.optInt("qty", 1), date = j.optLong("date", 0),
            )
        }
    }
}
