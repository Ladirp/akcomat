package cz.akcomat.data

import android.content.Context
import kotlinx.coroutines.flow.Flow
import java.util.concurrent.ConcurrentHashMap

/** Zvyk: co se kupuje a jak často (učí se z odškrtnutých nákupů). */
data class Habit(
    val groupKey: String,
    val name: String,
    val count: Int,
    val lastDate: Long,
    /** Průměrný odstup nákupů ve dnech (null = koupeno jen jednou). */
    val intervalDays: Double?,
    val avgPrice: Double?,
) {
    val daysSinceLast: Long get() = (System.currentTimeMillis() - lastDate) / 86_400_000L
    /** Blíží se čas dalšího nákupu (uplynulo aspoň 80 % obvyklého odstupu). */
    val due: Boolean get() = intervalDays != null && daysSinceLast >= intervalDays * 0.8
}

class Repository(ctx: Context) {
    private val db = AppDb.get(ctx)
    val sync = GitSync.get(ctx)
    private val kupi = KupiClient()
    private val rohlik = RohlikClient()
    private val statsCache = ConcurrentHashMap<String, PriceStats>()

    val deals: Flow<List<Deal>> = db.deals().all()
    val basket: Flow<List<BasketItem>> = db.basket().all()
    val purchases: Flow<List<Purchase>> = db.purchases().all()
    val lastRefresh: Flow<String?> = db.meta().observe("lastRefresh")
    val localityName: Flow<String?> = db.meta().observe("localityName")
    val watches: Flow<List<Watch>> = db.watches().all()

    suspend fun locality(): Locality {
        val m = db.meta()
        val id = m.get("localityId") ?: return Locality.MOHELNICE
        return Locality(m.get("localityName") ?: "?", id, m.get("subLocalityId") ?: "")
    }

    suspend fun setLocality(l: Locality) {
        val m = db.meta()
        m.put(Meta("localityId", l.localityId))
        m.put(Meta("subLocalityId", l.subLocalityId))
        m.put(Meta("localityName", l.name))
        statsCache.clear()
    }

    suspend fun searchLocality(q: String) = kupi.searchLocality(q)

    suspend fun hasDeals() = db.deals().count() > 0

    suspend fun lastRefreshMs(): Long = db.meta().get("lastRefresh")?.toLongOrNull() ?: 0L

    /** Stáhne čerstvé akce. Vrací text chyby, nebo null když vše proběhlo. */
    suspend fun refresh(progress: (Int, Int) -> Unit): String? {
        val errors = ArrayList<String>()
        val loc = locality()
        BlackBox.log("OBNOVA", "Start, lokalita ${loc.name} (${loc.localityId}/${loc.subLocalityId})")
        val extra = albertLocality(loc)
        val k = runCatching {
            val main = kupi.fetchAll(loc) { d, t -> progress(d, if (extra != null) t * 2 else t) }
            val albert = extra?.let { fetchAlbert(it) { d, t -> progress(t + d, t * 2) } }.orEmpty()
            // Hyper Albert má přednost před stejnou akcí z místní lokality.
            val ids = albert.map { it.id }.toHashSet()
            albert + main.filter { it.id !in ids }
        }
        k.exceptionOrNull()?.let { BlackBox.error("OBNOVA", "Stažení z Kupi.cz selhalo", it) }
        BlackBox.log("OBNOVA", "Kupi.cz: ${k.getOrNull()?.size ?: 0} akcí")
        k.getOrNull()?.takeIf { it.isNotEmpty() }?.let { db.deals().replaceSource("kupi|", it) }
            ?: errors.add("Kupi.cz (Lidl, Kaufland, Penny): " + (k.exceptionOrNull()?.message ?: "žádná data"))
        val r = runCatching { rohlik.fetchDeals() }
        r.exceptionOrNull()?.let { BlackBox.error("ROHLIK", "Rohlík selhal", it) } ?: BlackBox.log("ROHLIK", "${r.getOrNull()?.size ?: 0} akcí")
        r.getOrNull()?.takeIf { it.isNotEmpty() }?.let { db.deals().replaceSource("rohlik|", it) }
            ?: errors.add("Rohlík: " + (r.exceptionOrNull()?.message ?: "žádná data"))
        if (!k.getOrNull().isNullOrEmpty() || !r.getOrNull().isNullOrEmpty()) {
            db.meta().put(Meta("lastRefresh", System.currentTimeMillis().toString()))
        }
        return errors.takeIf { it.isNotEmpty() }?.joinToString("\n")
    }

    /** Lokalita pro Hyper Albert (Šumperk); null když je hlavní lokalita přímo Šumperk. */
    private suspend fun albertLocality(main: Locality): Locality? {
        if (normalize(main.name).startsWith(normalize(ALBERT_TOWN))) return null
        val m = db.meta()
        m.get("albertLoc")?.split('|')?.takeIf { it.size == 3 }?.let { return Locality(it[0], it[1], it[2]) }
        val found = kupi.searchLocality(ALBERT_TOWN).firstOrNull { normalize(it.name).startsWith(normalize(ALBERT_TOWN)) }
        if (found == null) { BlackBox.log("ALBERT", "Lokalitu $ALBERT_TOWN se nepodařilo najít"); return null }
        m.put(Meta("albertLoc", "${found.name}|${found.localityId}|${found.subLocalityId}"))
        BlackBox.log("ALBERT", "Lokalita ${found.name} (${found.localityId}/${found.subLocalityId})")
        return found
    }

    /** Akce Albert Hypermarket z letáku pro Šumperk (z ostatních obchodů tam se nebere nic). */
    private suspend fun fetchAlbert(loc: Locality, progress: (Int, Int) -> Unit): List<Deal> {
        val all = runCatching { kupi.fetchAll(loc, progress) }
            .onFailure { BlackBox.error("ALBERT", "Stažení akcí pro ${loc.name} selhalo", it) }.getOrDefault(emptyList())
        val alberts = all.filter { normalize(it.shop).startsWith("albert") }
        BlackBox.log("ALBERT", "Obchody v ${loc.name}: " + all.map { it.shop }.distinct().joinToString())
        // Když Kupi rozlišuje hypermarket a supermarket, bereme jen hypermarket.
        val hyper = alberts.filter { normalize(it.shop).contains("hyper") }.ifEmpty { alberts }
        BlackBox.log("ALBERT", "Hyper Albert ${loc.name}: ${hyper.size} akcí")
        return hyper.map { it.copy(shop = ALBERT, note = listOf(it.note, ALBERT_TOWN).filter { n -> n.isNotBlank() }.joinToString(" · ")) }
    }

    suspend fun othersInGroup(d: Deal): List<Deal> = db.deals().byGroup(d.groupId).filter { it.id != d.id }

    suspend fun verdict(d: Deal): Verdict {
        val pid = d.productId ?: return VerdictEngine.evaluate(d, null)
        val key = "$pid|${d.graphKey}"
        val stats = statsCache[key] ?: cachedStats(key) ?: kupi.priceStats(pid, d.graphKey, locality())
            ?.also { st ->
                db.stats().put(StatsRow(key, st.unit, st.lowest, st.avgAction, st.regular, st.actionShare, st.days, System.currentTimeMillis()))
            }
        stats?.let { statsCache[key] = it }
        return VerdictEngine.evaluate(d, stats)
    }

    /** Historie cen z databáze, pokud není starší než 3 dny. */
    private suspend fun cachedStats(key: String): PriceStats? {
        val r = db.stats().get(key) ?: return null
        if (System.currentTimeMillis() - r.fetchedAt > 3 * 86_400_000L) return null
        return PriceStats(r.unit, r.lowest, r.avgAction, r.regular, r.actionShare, r.days)
    }

    // ---- Hlídání ----

    suspend fun watchDeal(d: Deal) = db.watches().put(Watch(d.groupId, d.name, keyword = false))
    suspend fun watchKeyword(word: String) {
        val n = normalize(word)
        if (n.length >= 3) db.watches().put(Watch("kw-$n", word.trim(), keyword = true))
    }
    suspend fun unwatch(key: String) = db.watches().delete(key)

    /** Hlídané akce, o kterých ještě nepřišlo upozornění; rovnou je označí jako oznámené. */
    suspend fun newWatchedDeals(): List<Deal> {
        val w = db.watches().snapshot()
        if (w.isEmpty()) return emptyList()
        val now = System.currentTimeMillis()
        db.watches().pruneNotified(now - 60 * 86_400_000L)
        val seen = db.watches().notifiedIds().toHashSet()
        val all = db.deals().snapshot()
        val hits = all.filter { d -> d.id !in seen && (d.validTo == null || d.validTo >= now) && w.any { matchesWatch(it, d) } }
        db.watches().markNotified(hits.map { Notified(it.id) })
        return hits
    }

    // ---- Košík ----

    suspend fun addToBasket(d: Deal) {
        val existing = db.basket().byDeal(d.id)
        val item = existing?.copy(qty = existing.qty + 1, checked = false, updatedAt = System.currentTimeMillis())
            ?: BasketItem(dealId = d.id, groupKey = d.groupId, name = d.name, amount = d.amount, shop = d.shop, price = d.price,
                validTo = d.validTo, originalPrice = d.originalPrice)
        db.basket().insert(item)
        sync.changed()
    }

    suspend fun addManual(name: String, shop: String) {
        if (name.isBlank()) return
        val item = BasketItem(dealId = null, groupKey = "name-" + normalize(name), name = name.trim(), amount = "", shop = shop, price = null, validTo = null)
        db.basket().insert(item)
        sync.changed()
    }

    suspend fun updateItem(i: BasketItem) { db.basket().update(i.copy(updatedAt = System.currentTimeMillis())); sync.changed() }
    suspend fun deleteItem(i: BasketItem) {
        db.basket().delete(i.uid)
        db.tombstones().put(listOf(Tombstone(i.uid)))
        sync.changed()
    }

    /** Odškrtnuté položky se zapíšou do historie nákupů a z košíku zmizí. Vrací počet. */
    suspend fun finishShopping(): Int {
        val done = db.basket().checked()
        if (done.isEmpty()) return 0
        val now = System.currentTimeMillis()
        val list = done.map { Purchase(groupKey = it.groupKey, name = it.name, shop = it.shop, price = it.price, qty = it.qty, date = now) }
        db.purchases().insertAll(list)
        db.basket().deleteChecked()
        db.tombstones().put(done.map { Tombstone(it.uid) })
        sync.changed()
        return done.size
    }

    suspend fun deletePurchase(p: Purchase) {
        db.purchases().delete(p.uid)
        db.tombstones().put(listOf(Tombstone(p.uid)))
        sync.changed()
    }

    companion object {
        const val ALBERT = "Albert Hypermarket"
        const val ALBERT_TOWN = "Šumperk"

        fun matchesWatch(w: Watch, d: Deal): Boolean =
            if (w.keyword) normalize(d.name).contains(w.key.removePrefix("kw-")) else d.groupId == w.key

        fun habits(purchases: List<Purchase>): List<Habit> = purchases.groupBy { it.groupKey }.map { (key, list) ->
            // Více nákupů v jednom dni = jeden nákup.
            val days = list.map { it.date / 86_400_000L }.distinct().sorted()
            val interval = if (days.size >= 2) (days.last() - days.first()).toDouble() / (days.size - 1) else null
            val prices = list.mapNotNull { it.price }
            Habit(
                groupKey = key,
                name = list.maxBy { it.date }.name,
                count = days.size,
                lastDate = list.maxOf { it.date },
                intervalDays = interval?.takeIf { it > 0 },
                avgPrice = if (prices.isNotEmpty()) prices.average() else null,
            )
        }.sortedWith(compareByDescending<Habit> { it.due }.thenByDescending { it.count })
    }
}
