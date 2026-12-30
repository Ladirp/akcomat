package cz.akcomat.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import cz.akcomat.data.BasketItem
import cz.akcomat.data.Deal
import cz.akcomat.data.Habit
import cz.akcomat.data.Locality
import cz.akcomat.data.Notifier
import kotlinx.coroutines.sync.withPermit
import cz.akcomat.data.Repository
import cz.akcomat.data.Verdict
import cz.akcomat.data.normalize
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class Sort(val label: String) { DISCOUNT("největší sleva"), PRICE("nejnižší cena"), NAME("abecedně"), ENDING("brzy končí") }

data class DealUi(
    val deal: Deal,
    /** Kupuje se pravidelně (podle historie). */
    val habit: Boolean,
    /** Nejlevnější z vybraných obchodů u stejného výrobku. */
    val cheapest: Boolean,
    /** Kolik dalších obchodů má stejný výrobek v akci. */
    val others: Int,
    val inBasket: Boolean,
    /** Hlídaný výrobek nebo slovo. */
    val watched: Boolean = false,
)

data class Filters(
    val query: String = "",
    val shops: Set<String> = MAIN_SHOPS,
    val otherShops: Boolean = false,
    val category: String? = null,
    val onlyHabits: Boolean = false,
    val onlyWatched: Boolean = false,
    val sort: Sort = Sort.DISCOUNT,
)

val MAIN_SHOPS = setOf("Lidl", "Kaufland", "Penny Market", "Rohlík")

/** Proč hledání nic nenašlo: kolik shod je schovaných filtrem a kde. */
data class SearchHint(val hiddenCount: Int, val hiddenShops: List<String>, val kupiMissing: Boolean)

data class RefreshState(val running: Boolean = false, val done: Int = 0, val total: Int = 0, val error: String? = null)

class MainViewModel(app: Application) : AndroidViewModel(app) {
    val repo = Repository(app)

    val filters = MutableStateFlow(Filters())
    val refresh = MutableStateFlow(RefreshState())

    val habits: StateFlow<List<Habit>> = repo.purchases.map { Repository.habits(it) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val basket: StateFlow<List<BasketItem>> = repo.basket.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val allDeals: StateFlow<List<Deal>> = repo.deals.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val categories: StateFlow<List<String>> = allDeals.map { d -> d.map { it.category }.distinct() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val lastRefresh: StateFlow<Long> = repo.lastRefresh.map { it?.toLongOrNull() ?: 0L }
        .stateIn(viewModelScope, SharingStarted.Eagerly, 0L)

    val localityName: StateFlow<String> = repo.localityName.map { it ?: Locality.MOHELNICE.name }
        .stateIn(viewModelScope, SharingStarted.Eagerly, Locality.MOHELNICE.name)

    val watches: StateFlow<List<cz.akcomat.data.Watch>> = repo.watches.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val base = combine(allDeals, filters, habits, basket) { all, f, hab, bas -> Quad(all, f, hab, bas) }

    val deals: StateFlow<List<DealUi>> = combine(base, watches) { q, w ->
        val all = q.a; val f = q.b; val hab = q.c; val bas = q.d
        val habitKeys = hab.map { it.groupKey }.toSet()
        val habitNames = hab.filter { it.groupKey.startsWith("name-") }.map { it.groupKey.removePrefix("name-") }.filter { it.length >= 3 }
        val basketIds = bas.mapNotNull { it.dealId }.toSet()
        fun shopOk(s: String) = s in f.shops || (f.otherShops && s !in MAIN_SHOPS)
        val now = System.currentTimeMillis()
        val visible = all.filter { d -> shopOk(d.shop) && (d.validTo == null || d.validTo >= now) }
        val byGroup = visible.groupBy { it.groupId }
        val q = normalize(f.query)
        visible.asSequence()
            .filter { f.category == null || it.category == f.category }
            .filter { q.isBlank() || normalize(it.name).contains(q) || normalize(it.note).contains(q) }
            .map { d ->
                val n = normalize(d.name)
                val habit = d.groupId in habitKeys || habitNames.any { n.contains(it) }
                val group = byGroup[d.groupId].orEmpty()
                DealUi(
                    deal = d,
                    habit = habit,
                    cheapest = group.size > 1 && d.price <= group.minOf { it.price },
                    others = group.map { it.shop }.distinct().count { it != d.shop },
                    inBasket = d.id in basketIds,
                    watched = w.any { Repository.matchesWatch(it, d) },
                )
            }
            .filter { !f.onlyHabits || it.habit }
            .filter { !f.onlyWatched || it.watched }
            .sortedWith(
                compareByDescending<DealUi> { it.watched }.thenByDescending { it.habit }.then(
                    when (f.sort) {
                        Sort.DISCOUNT -> compareByDescending { it.deal.discountPct ?: 0 }
                        Sort.PRICE -> compareBy { it.deal.price }
                        Sort.NAME -> compareBy { normalize(it.deal.name) }
                        Sort.ENDING -> compareBy { it.deal.validTo ?: Long.MAX_VALUE }
                    }
                )
            )
            .toList()
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val syncStatus = repo.sync.status
    val syncRepo = repo.sync.repo
    val lastSync = repo.sync.lastSync
    val syncError = repo.sync.lastError

    /** done(null) = propojeno, jinak text chyby. */
    fun configureSync(repoName: String, token: String, done: (String?) -> Unit) = viewModelScope.launch { done(repo.sync.configure(repoName, token)) }
    fun joinSync(code: String, done: (String?) -> Unit) = viewModelScope.launch { done(repo.sync.join(code)) }
    fun leaveSync() = viewModelScope.launch { repo.sync.leave() }
    fun syncNow() = repo.sync.syncNow()
    fun inviteCode(): String? = repo.sync.inviteCode()

    fun watch(d: Deal) = viewModelScope.launch { repo.watchDeal(d) }
    fun watchKeyword(w: String) = viewModelScope.launch { repo.watchKeyword(w) }
    fun unwatch(key: String) = viewModelScope.launch { repo.unwatch(key) }

    private val verdictLimit = kotlinx.coroutines.sync.Semaphore(3)
    private val verdicts = java.util.concurrent.ConcurrentHashMap<String, Verdict>()

    /** Verdikt pro kartu v seznamu (omezeně paralelně, s pamětí). */
    suspend fun cardVerdict(d: Deal): Verdict? {
        if (d.productId == null) return null
        verdicts[d.id]?.let { return it }
        return verdictLimit.withPermit { runCatching { repo.verdict(d) }.getOrNull() }?.also { verdicts[d.id] = it }
    }

    val searchHint: StateFlow<SearchHint> = combine(allDeals, filters) { all, f ->
        val now = System.currentTimeMillis()
        val q = normalize(f.query)
        val live = all.filter { it.validTo == null || it.validTo >= now }
        val hidden = if (q.isBlank()) emptyList() else live.filter { d ->
            (normalize(d.name).contains(q) || normalize(d.note).contains(q)) &&
                !((d.shop in f.shops || (f.otherShops && d.shop !in MAIN_SHOPS)) && (f.category == null || d.category == f.category))
        }
        SearchHint(
            hiddenCount = hidden.size,
            hiddenShops = hidden.map { it.shop.removeSuffix(" Market") }.distinct().take(4),
            kupiMissing = all.isNotEmpty() && live.none { it.id.startsWith("kupi|") },
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, SearchHint(0, emptyList(), false))

    /** Zruší filtry obchodů a kategorií, ať je vidět vše, co odpovídá hledání. */
    fun showAllShops() { filters.value = filters.value.copy(shops = MAIN_SHOPS, otherShops = true, category = null, onlyHabits = false, onlyWatched = false) }

    init {
        Notifier.schedule(app)
        repo.sync.onForeground()
        viewModelScope.launch {
            val stale = System.currentTimeMillis() - repo.lastRefreshMs() > 6 * 3600_000L
            if (!repo.hasDeals() || stale) doRefresh()
        }
    }

    fun doRefresh() {
        if (refresh.value.running) return
        viewModelScope.launch {
            refresh.value = RefreshState(running = true)
            val err = repo.refresh { d, t -> refresh.value = refresh.value.copy(done = d, total = t) }
            refresh.value = RefreshState(running = false, error = err)
            Notifier.notifyDeals(getApplication(), repo.newWatchedDeals())
        }
    }

    fun setFilters(f: Filters) { filters.value = f }

    fun add(d: Deal) = viewModelScope.launch { repo.addToBasket(d) }
    fun addManual(name: String, shop: String) = viewModelScope.launch { repo.addManual(name, shop) }
    fun update(i: BasketItem) = viewModelScope.launch { repo.updateItem(i) }
    fun delete(i: BasketItem) = viewModelScope.launch { repo.deleteItem(i) }
    fun finishShopping(done: (Int) -> Unit) = viewModelScope.launch { done(repo.finishShopping()) }

    suspend fun verdict(d: Deal): Verdict = repo.verdict(d)
    suspend fun others(d: Deal): List<Deal> = repo.othersInGroup(d)

    suspend fun searchLocality(q: String) = repo.searchLocality(q)
    fun setLocality(l: Locality) = viewModelScope.launch { repo.setLocality(l); doRefresh() }
}

private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)
