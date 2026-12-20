package cz.akcomat.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.OffsetDateTime

/** Akce z Rohlik.cz – „Cenové trháky týdne“ (stejná data jako na úvodní stránce webu). */
class RohlikClient {
    companion object {
        const val BASE = "https://www.rohlik.cz"
        const val SHOP = "Rohlík"
    }

    private fun get(path: String): String {
        val c = (URL(BASE + path).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000; readTimeout = 30_000
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Accept-Language", "cs-CZ")
            setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Mobile Safari/537.36")
        }
        if (c.responseCode != 200) error("Rohlík HTTP ${c.responseCode}")
        return c.inputStream.bufferedReader().use { it.readText() }
    }

    suspend fun fetchDeals(): List<Deal> = withContext(Dispatchers.IO) {
        val slider = JSONObject(get("/api/v3/homepage/components/products-slider/price-hits"))
        val idsArr = slider.optJSONArray("productIds") ?: JSONArray()
        val ids = (0 until idsArr.length()).map { idsArr.get(it).toString() }.distinct()
        if (ids.isEmpty()) return@withContext emptyList()
        ids.chunked(30).flatMap { chunk ->
            val q = chunk.joinToString("&") { "products=$it" } + "&categoryType=sales"
            val arr = JSONArray(get("/api/v1/products/card?$q"))
            (0 until arr.length()).mapNotNull { parse(arr.getJSONObject(it)) }
        }
    }

    private fun parse(j: JSONObject): Deal? {
        val id = j.opt("productId")?.toString() ?: return null
        val prices = j.optJSONObject("prices") ?: return null
        val sale = prices.optDouble("salePrice").takeIf { !it.isNaN() && it > 0 }
        val orig = prices.optDouble("originalPrice").takeIf { !it.isNaN() && it > 0 }
        val price = sale ?: orig ?: return null
        val pct = if (sale != null && orig != null && orig > sale) Math.round((1 - sale / orig) * 100).toInt() else null
        val till = prices.optString("saleValidTill").takeIf { it.isNotBlank() && it != "null" }
            ?.let { runCatching { OffsetDateTime.parse(it).toInstant().toEpochMilli() }.getOrNull() }
        val unit = j.optString("unit")
        val unitPrice = prices.optDouble("unitPrice").takeIf { !it.isNaN() && it > 0 }
            ?.let { "%.2f Kč / 1 %s".format(it, unit).replace('.', ',') }.orEmpty()
        val name = j.optString("name")
        val slug = j.optString("slug")
        val validity = till?.let {
            val d = java.time.Instant.ofEpochMilli(it).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
            "do ${d.dayOfMonth}. ${d.monthValue}."
        }.orEmpty()
        return Deal(
            id = "rohlik|$id",
            groupId = "rohlik-$id",
            productId = null,
            productSlug = slug,
            name = name,
            amount = j.optString("textualAmount"),
            shop = SHOP,
            price = price,
            unitPrice = unitPrice,
            discountPct = pct,
            originalPrice = orig,
            validFrom = null,
            validTo = till,
            validityText = validity,
            note = "rozvoz až domů",
            club = "",
            imageUrl = j.optJSONObject("image")?.optString("path")?.takeIf { it.startsWith("http") },
            url = "$BASE/$id-$slug",
            category = "Rohlík – cenové trháky",
            graphKey = null,
        )
    }
}
