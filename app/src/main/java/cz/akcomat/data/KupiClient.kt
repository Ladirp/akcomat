package cz.akcomat.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.jsoup.Connection
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.atomic.AtomicInteger

/** Lokalita na Kupi.cz (obě čísla vrací našeptávač /get-mesto). */
data class Locality(val name: String, val localityId: String, val subLocalityId: String) {
    companion object {
        val MOHELNICE = Locality("Mohelnice", "9414689", "3416706")
    }
}

/** Historie cen výrobku z grafu na Kupi.cz. */
data class PriceStats(
    val unit: String,
    /** Nejnižší akční cena za sledované období. */
    val lowest: Double?,
    /** Průměrná akční cena. */
    val avgAction: Double?,
    /** Běžná (neakční) cena podle Kupi. */
    val regular: Double?,
    /** Podíl dní, kdy byl výrobek někde v akci (0..1). */
    val actionShare: Double,
    val days: Int,
)

/**
 * Čte akce z Kupi.cz (stejné stránky, jaké vidí prohlížeč). Bere je po kategoriích potravin a drogerie,
 * protože tam jsou u každého výrobku ceny ze všech obchodů v okolí – rovnou z toho vzniká srovnání.
 */
class KupiClient {
    @Volatile private var lastError: String? = null
    companion object {
        const val BASE = "https://www.kupi.cz"
        /** Desktopový prohlížeč – mobilní verze Kupi.cz nemá akce přímo ve stránce. */
        const val UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

        /** Kategorie Kupi.cz, které dávají smysl pro nákup potravin. slug -> český název. */
        val CATEGORIES = linkedMapOf(
            "ovoce-a-zelenina" to "Ovoce a zelenina",
            "maso-drubez-a-ryby" to "Maso a ryby",
            "mlecne-vyrobky-a-vejce" to "Mléčné a vejce",
            "pecivo" to "Pečivo",
            "lahudky" to "Lahůdky a uzeniny",
            "konzervy" to "Konzervy",
            "mrazene-a-instantni-potraviny" to "Mražené a instantní",
            "vareni-a-peceni" to "Vaření a pečení",
            "sladkosti-a-slane-snacky" to "Sladké a slané",
            "nealko-napoje" to "Nealko nápoje",
            "alkohol" to "Alkohol",
            "zdrava-vyziva" to "Zdravá výživa",
            "pro-deti" to "Pro děti",
            "drogerie" to "Drogerie",
            "domacnost" to "Domácnost",
            "mazlicci" to "Mazlíčci",
        )
        private const val MAX_PAGES = 25
    }

    private fun conn(url: String, loc: Locality): Connection = Jsoup.connect(url)
        .userAgent(UA)
        .header("Accept-Language", "cs-CZ,cs;q=0.9")
        .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
        .cookie("user_locality", loc.localityId)
        .cookie("user_slocality", loc.subLocalityId)
        .timeout(30_000)
        .maxBodySize(0)
        .ignoreHttpErrors(true)

    /** Stáhne všechny akce ze všech kategorií. progress(hotovo, celkem kategorií). */
    suspend fun fetchAll(loc: Locality, progress: (Int, Int) -> Unit): List<Deal> = withContext(Dispatchers.IO) {
        val sem = Semaphore(5)
        val done = AtomicInteger(0)
        val total = CATEGORIES.size
        progress(0, total)
        val lists = coroutineScope {
            CATEGORIES.map { (slug, title) ->
                async {
                    sem.withPermit {
                        val r = runCatching { fetchCategory(slug, title, loc) }
                            .onFailure { lastError = it.message; BlackBox.error("KUPI", "Kategorie $slug selhala", it) }
                            .onSuccess { BlackBox.log("KUPI", "Kategorie $slug: ${it.size} akcí") }
                            .getOrDefault(emptyList())
                        progress(done.incrementAndGet(), total)
                        r
                    }
                }
            }.awaitAll()
        }
        // Stejná akce může být ve více kategoriích – první výskyt vyhrává.
        val seen = HashSet<String>()
        val all = lists.flatten().filter { seen.add(it.id) }
        if (all.isEmpty()) error(lastError ?: "žádná data")
        all
    }

    private fun fetchCategory(slug: String, title: String, loc: Locality): List<Deal> {
        val out = LinkedHashMap<String, Deal>()
        for (page in 1..MAX_PAGES) {
            val url = if (page == 1) "$BASE/slevy/$slug" else "$BASE/slevy/$slug?page=$page"
            val res = conn(url, loc).execute()
            if (res.statusCode() != 200) {
                if (page == 1) {
                    BlackBox.log("KUPI", "HTTP ${res.statusCode()} $url, odpověď: " + res.body().take(300).replace(Regex("\\s+"), " "))
                    error("Kupi.cz odpovědělo HTTP ${res.statusCode()}")
                }
                break
            }
            val doc = res.parse()
            val parsed = parseList(doc, title)
            if (parsed.isEmpty()) {
                if (page == 1) {
                    val classes = doc.select("[class]").flatMap { it.classNames() }
                        .filter { c -> listOf("product", "discount", "price", "item", "offer").any { c.contains(it) } }
                        .groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.take(12)
                        .joinToString { "${it.key}=${it.value}" }
                    BlackBox.log("KUPI", "Prázdná stránka $url (titulek: ${doc.title().take(80)}, ${doc.html().length} znaků, třídy: $classes)")
                }
                break
            }
            val before = out.size
            parsed.forEach { out.putIfAbsent(it.id, it) }
            if (out.size == before) break
        }
        if (out.isEmpty()) error("Kupi.cz nevrátilo žádné akce pro $slug")
        return out.values.toList()
    }

    fun parseList(doc: Document, category: String): List<Deal> {
        val out = ArrayList<Deal>()
        for (g in doc.select(".group_discounts")) {
            val prod = g.selectFirst(".product--wrap") ?: continue
            val productId = prod.attr("data-product-id").ifBlank { null }
            val nameEl = prod.selectFirst(".product_name h2 strong") ?: continue
            val name = nameEl.text().trim()
            val link = prod.selectFirst(".product_name a[href^=/sleva/]")?.attr("href")
            val slug = link?.removePrefix("/sleva/")?.substringBefore('?')
            val img = prod.selectFirst(".product_image img")?.let { it.attr("data-src").ifBlank { it.attr("src") } }
                ?.takeIf { it.startsWith("http") && !it.contains("no_img") }
            for (row in g.select(".discount_row")) {
                parseRow(row, productId, slug, name, img, category)?.let { out += it }
            }
        }
        return out
    }

    private fun parseRow(row: Element, productId: String?, slug: String?, name: String, img: String?, category: String): Deal? =
        makeDeal(
            discountId = row.attr("data-discount"), productId = productId, slug = slug, name = name, img = img,
            shopText = row.selectFirst(".discounts_shop_name")?.text(),
            priceText = row.selectFirst(".discount_price_value")?.text(),
            amountText = row.selectFirst(".discount_amount")?.text(),
            pctText = row.selectFirst(".discount_percentage")?.text(),
            unitText = row.selectFirst(".price_per_unit")?.text(),
            validityText = row.selectFirst(".discounts_validity")?.text(),
            noteText = row.selectFirst(".discount_note")?.text(),
            clubText = row.selectFirst(".discounts_club")?.text(),
            leaflet = row.selectFirst("a.btn_link_leaflet")?.attr("href"),
            key = row.attr("data-key"),
            category = category,
        )

    /** Sestaví akci z textů na stránce (sdílí čtení přes Jsoup i přes vestavěný prohlížeč). */
    fun makeDeal(
        discountId: String, productId: String?, slug: String?, name: String, img: String?,
        shopText: String?, priceText: String?, amountText: String?, pctText: String?, unitText: String?,
        validityText: String?, noteText: String?, clubText: String?, leaflet: String?, key: String?, category: String,
    ): Deal? {
        if (discountId.isBlank() || name.isBlank()) return null
        fun clean(t: String?) = t?.replace('\u00a0', ' ')?.replace(Regex("\\s+"), " ")?.trim().orEmpty()
        val shop = clean(shopText).takeIf { it.isNotBlank() } ?: return null
        val price = parsePrice(priceText) ?: return null
        val amount = clean(amountText).removePrefix("/").trim()
        val pct = pctText?.let { Regex("(\\d+)").find(it)?.value?.toIntOrNull() }
        val validity = clean(validityText)
        val (from, to) = parseValidity(validity)
        val original = pct?.takeIf { it in 1..95 }?.let { Math.round(price / (1 - it / 100.0) * 10) / 10.0 }
        val image = img?.takeIf { it.startsWith("http") && !it.contains("no_img") }
        val pid = productId?.takeIf { it.isNotBlank() }
        val sl = slug?.takeIf { it.isNotBlank() }
        return Deal(
            id = "kupi|$discountId",
            groupId = pid?.let { "kupi-$it" } ?: "name-${normalize(name)}",
            productId = pid,
            productSlug = sl,
            name = name.trim(),
            amount = amount,
            shop = shop,
            price = price,
            unitPrice = clean(unitText),
            discountPct = pct,
            originalPrice = original,
            validFrom = from,
            validTo = to,
            validityText = validity,
            note = clean(noteText),
            club = clean(clubText),
            imageUrl = image,
            url = BASE + (leaflet?.takeIf { it.isNotBlank() } ?: sl?.let { "/sleva/$it" } ?: ""),
            category = category,
            graphKey = key?.takeIf { it.isNotBlank() },
        )
    }

    /** Historie cen výrobku (stejný graf jako na stránce produktu). */
    suspend fun priceStats(productId: String, key: String?, loc: Locality): PriceStats? = withContext(Dispatchers.IO) {
        runCatching {
            val c = conn("$BASE/graph", loc).method(Connection.Method.POST)
                .header("X-Requested-With", "XMLHttpRequest")
                .data("graph[product]", productId)
            if (key != null) c.data("graph[key]", key).data("graph[amount]", key.substringBefore('-'))
            val body = c.execute().body()
            parseGraph(body).also { if (it == null) BlackBox.log("GRAF", "Bez dat pro $productId ($key), odpověď ${body.length} znaků") }
        }.onFailure { BlackBox.error("GRAF", "Historie cen $productId selhala", it) }.getOrNull()
    }

    fun parseGraph(body: String): PriceStats? {
        fun series(k: String): List<Pair<Long, Double>> {
            val raw = Regex("\"$k\":\"(.*?)\"(,|\\})").find(body)?.groupValues?.get(1) ?: return emptyList()
            return Regex("\\[?(\\d{12,14}),\\s*([0-9.]+)").findAll(raw).map { it.groupValues[1].toLong() to it.groupValues[2].toDouble() }.toList()
        }
        val low = series("low")
        val avg = series("avg")
        val bef = series("bef")
        if (low.isEmpty() && bef.isEmpty()) return null
        val unit = Regex("\"unit\":\"([^\"]*)\"").find(body)?.groupValues?.get(1).orEmpty()
        val now = System.currentTimeMillis()
        val past = low.filter { it.first <= now }
        val lows = past.map { it.second }.filter { it > 0 }
        val avgs = avg.filter { it.first <= now }.map { it.second }.filter { it > 0 }
        val regular = bef.filter { it.first <= now }.lastOrNull { it.second > 0 }?.second
            ?: bef.lastOrNull { it.second > 0 }?.second
        return PriceStats(
            unit = unit,
            lowest = lows.minOrNull(),
            avgAction = if (avgs.isNotEmpty()) avgs.average() else null,
            regular = regular,
            actionShare = if (past.isNotEmpty()) lows.size.toDouble() / past.size else 0.0,
            days = past.size,
        )
    }

    /** Našeptávač lokalit (pro změnu města v nastavení). */
    suspend fun searchLocality(q: String): List<Locality> = withContext(Dispatchers.IO) {
        runCatching {
            val body = Jsoup.connect("$BASE/get-mesto?mesto=" + java.net.URLEncoder.encode(q, "UTF-8") + "&sgm=1")
                .userAgent(UA).ignoreContentType(true).timeout(15_000).execute().body()
            val arr = JSONArray(body)
            (0 until arr.length()).map { arr.getJSONObject(it) }
                .filter { it.has("ares_id") && it.has("id") }
                .map { Locality(it.optString("first_row") + ", " + it.optString("second_row"), it.get("ares_id").toString(), it.get("id").toString()) }
        }.getOrDefault(emptyList())
    }
}

fun parsePrice(s: String?): Double? {
    if (s == null) return null
    val m = Regex("(\\d[\\d\\s\u00a0]*)(?:,(\\d+))?").find(s) ?: return null
    val whole = m.groupValues[1].replace(Regex("[\\s\u00a0]"), "")
    val dec = m.groupValues[2].ifBlank { "0" }
    return "$whole.$dec".toDoubleOrNull()
}

/** "po 21. 12. – čt 24. 12." / "do středy 23. 12." / "dnes končí" / "zítra končí" -> (od, do) v ms. */
fun parseValidity(text: String, today: LocalDate = LocalDate.now()): Pair<Long?, Long?> {
    val zone = ZoneId.systemDefault()
    fun ms(d: LocalDate, end: Boolean) = (if (end) d.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1
        else d.atStartOfDay(zone).toInstant().toEpochMilli())
    val t = text.lowercase()
    if (t.contains("dnes končí")) return null to ms(today, true)
    if (t.contains("zítra končí")) return null to ms(today.plusDays(1), true)
    val dates = Regex("(\\d{1,2})\\.\\s*(\\d{1,2})\\.(\\s*(\\d{4}))?").findAll(t).mapNotNull { m ->
        val d = m.groupValues[1].toInt(); val mo = m.groupValues[2].toInt()
        val y = m.groupValues[4].toIntOrNull()
        runCatching {
            if (y != null) LocalDate.of(y, mo, d) else {
                // Rok podle nejbližšího data k dnešku (přelom roku).
                listOf(today.year - 1, today.year, today.year + 1).map { LocalDate.of(it, mo, d) }
                    .minBy { kotlin.math.abs(it.toEpochDay() - today.toEpochDay()) }
            }
        }.getOrNull()
    }.toList()
    return when {
        dates.size >= 2 -> ms(dates[0], false) to ms(dates[1], true)
        dates.size == 1 && t.startsWith("od") -> ms(dates[0], false) to null
        dates.size == 1 -> null to ms(dates[0], true)
        else -> null to null
    }
}

/** Zjednodušený název pro porovnávání (bez diakritiky, malá písmena). */
fun normalize(s: String): String = java.text.Normalizer.normalize(s.lowercase(), java.text.Normalizer.Form.NFD)
    .replace(Regex("\\p{Mn}+"), "")
    .replace(Regex("[^a-z0-9]+"), " ")
    .trim()
