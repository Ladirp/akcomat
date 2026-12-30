package cz.akcomat.data

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.util.Collections
import kotlin.coroutines.resume

/**
 * Záložní čtení Kupi.cz přes skrytý vestavěný prohlížeč (WebView). Použije se, když web odmítne
 * přímé stažení z aplikace – prohlížeč se chová jako běžný Chrome v telefonu.
 * Stránky se stahují uvnitř prohlížeče (fetch) a do aplikace jdou jen vytažené řádky akcí.
 */
class KupiWebFetcher(private val ctx: Context, private val kupi: KupiClient) {

    @SuppressLint("SetJavaScriptEnabled")
    suspend fun fetchAll(loc: Locality, progress: (Int, Int) -> Unit): List<Deal> {
        val report = progress
        val rows = Collections.synchronizedList(ArrayList<Pair<String, JSONObject>>())
        val result = withTimeoutOrNull(3 * 60_000L) {
            withContext(Dispatchers.Main) {
                suspendCancellableCoroutine<String?> { cont ->
                    val cm = CookieManager.getInstance()
                    cm.setAcceptCookie(true)
                    cm.setCookie("https://www.kupi.cz", "user_locality=${loc.localityId}; path=/")
                    cm.setCookie("https://www.kupi.cz", "user_slocality=${loc.subLocalityId}; path=/")
                    val wv = WebView(ctx.applicationContext)
                    var started = false
                    var finished = false
                    fun finish(err: String?) {
                        if (finished) return
                        finished = true
                        wv.post { runCatching { wv.stopLoading(); wv.destroy() } }
                        if (cont.isActive) cont.resume(err)
                    }
                    wv.settings.javaScriptEnabled = true
                    wv.settings.domStorageEnabled = true
                    wv.settings.blockNetworkImage = true
                    wv.settings.userAgentString = KupiClient.UA
                    wv.addJavascriptInterface(object {
                        @JavascriptInterface fun rows(category: String, json: String) {
                            runCatching {
                                val a = JSONArray(json)
                                for (i in 0 until a.length()) rows += category to a.getJSONObject(i)
                            }
                        }
                        @JavascriptInterface fun progress(done: Int, total: Int) = report(done, total)
                        @JavascriptInterface fun log(msg: String) = BlackBox.log("WEB", msg)
                        @JavascriptInterface fun done() { wv.post { finish(null) } }
                    }, "AkcBridge")
                    wv.webViewClient = object : WebViewClient() {
                        override fun onPageFinished(view: WebView, url: String) {
                            if (started || finished) return
                            view.evaluateJavascript("document.querySelectorAll('.group_discounts').length") { n ->
                                val count = n?.trim('"')?.toIntOrNull() ?: 0
                                BlackBox.log("WEB", "Načteno $url, skupin akcí: $count")
                                if (count > 0 && !started) {
                                    started = true
                                    view.evaluateJavascript(script(), null)
                                } else if (!started) {
                                    // Stránka bez akcí – počkej chvíli na případné přesměrování, pak to vzdej.
                                    view.postDelayed({ if (!started) finish("stránka bez akcí") }, 15_000)
                                }
                            }
                        }
                    }
                    cont.invokeOnCancellation { wv.post { runCatching { wv.destroy() } } }
                    BlackBox.log("WEB", "Zkouším záložní načtení přes vestavěný prohlížeč")
                    wv.loadUrl("${KupiClient.BASE}/slevy/pecivo")
                }
            }
        }
        BlackBox.log("WEB", "Konec záložního načtení: ${rows.size} řádků" + (result?.let { ", chyba: $it" } ?: ""))
        val seen = HashSet<String>()
        return rows.toList().mapNotNull { (cat, o) ->
            kupi.makeDeal(
                discountId = o.optString("id"), productId = o.optString("pid"),
                slug = o.optString("href").removePrefix("/sleva/").substringBefore('?'),
                name = o.optString("name"), img = o.optString("img"),
                shopText = o.optString("shop"), priceText = o.optString("price"), amountText = o.optString("amount"),
                pctText = o.optString("pct"), unitText = o.optString("unit"), validityText = o.optString("validity"),
                noteText = o.optString("note"), clubText = o.optString("club"), leaflet = o.optString("leaflet"),
                key = o.optString("key"), category = cat,
            )
        }.filter { seen.add(it.id) }
    }

    private fun script(): String {
        val cats = JSONArray(KupiClient.CATEGORIES.map { JSONArray(listOf(it.key, it.value)) }).toString()
        return """
        (async function(cats){
          const txt = e => e ? e.textContent.replace(/\s+/g,' ').trim() : '';
          let done = 0;
          async function cat(slug, title){
            const seen = new Set();
            for (let p = 1; p <= 25; p++) {
              const r = await fetch('/slevy/' + slug + (p > 1 ? '?page=' + p : ''), {credentials: 'include'});
              if (!r.ok) { if (p == 1) AkcBridge.log('HTTP ' + r.status + ' ' + slug); break; }
              const d = new DOMParser().parseFromString(await r.text(), 'text/html');
              const rows = [];
              for (const g of d.querySelectorAll('.group_discounts')) {
                const prod = g.querySelector('.product--wrap'); if (!prod) continue;
                const nameEl = prod.querySelector('.product_name h2 strong'); if (!nameEl) continue;
                const a = prod.querySelector('.product_name a[href^="/sleva/"]');
                const img = prod.querySelector('.product_image img');
                for (const row of g.querySelectorAll('.discount_row')) {
                  const id = row.getAttribute('data-discount'); if (!id || seen.has(id)) continue; seen.add(id);
                  const lf = row.querySelector('a.btn_link_leaflet');
                  rows.push({id: id, pid: prod.getAttribute('data-product-id') || '', name: txt(nameEl),
                    href: a ? a.getAttribute('href') : '', img: img ? (img.getAttribute('data-src') || img.getAttribute('src') || '') : '',
                    shop: txt(row.querySelector('.discounts_shop_name')), price: txt(row.querySelector('.discount_price_value')),
                    amount: txt(row.querySelector('.discount_amount')), pct: txt(row.querySelector('.discount_percentage')),
                    unit: txt(row.querySelector('.price_per_unit')), validity: txt(row.querySelector('.discounts_validity')),
                    note: txt(row.querySelector('.discount_note')), club: txt(row.querySelector('.discounts_club')),
                    leaflet: lf ? (lf.getAttribute('href') || '') : '', key: row.getAttribute('data-key') || ''});
                }
              }
              if (!rows.length) break;
              AkcBridge.rows(title, JSON.stringify(rows));
            }
          }
          const queue = cats.slice();
          async function worker(){
            while (queue.length) {
              const c = queue.shift();
              try { await cat(c[0], c[1]); } catch (e) { AkcBridge.log('JS ' + c[0] + ': ' + e); }
              AkcBridge.progress(++done, cats.length);
            }
          }
          await Promise.all([worker(), worker(), worker(), worker()]);
          AkcBridge.done();
        })($cats);
        """.trimIndent()
    }
}
