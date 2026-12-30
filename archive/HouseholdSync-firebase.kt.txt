package cz.akcomat.data

import android.content.Context
import android.net.Uri
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.DatabaseReference
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener
import cz.akcomat.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.security.SecureRandom

/**
 * Společný košík domácnosti: košík a historie nákupů se zrcadlí do Firebase Realtime Database
 * pod /households/{id}. Kdo zná odkaz (id), vidí a mění stejný košík. Lokální Room zůstává zdrojem pro UI.
 */
class HouseholdSync(private val ctx: Context, private val db: AppDb) {
    enum class Status { UNAVAILABLE, OFF, CONNECTING, LIVE, ERROR }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _status = MutableStateFlow(Status.OFF)
    val status: StateFlow<Status> = _status
    private val _householdId = MutableStateFlow<String?>(null)
    val householdId: StateFlow<String?> = _householdId

    private var root: DatabaseReference? = null
    private val listeners = ArrayList<Pair<DatabaseReference, ValueEventListener>>()

    val available: Boolean by lazy {
        BuildConfig.HAS_FIREBASE && runCatching { FirebaseApp.getApps(ctx).isNotEmpty() || FirebaseApp.initializeApp(ctx) != null }.getOrDefault(false)
    }

    private val database: FirebaseDatabase by lazy {
        FirebaseDatabase.getInstance().also { runCatching { it.setPersistenceEnabled(true) } }
    }

    /** Po startu aplikace – pokud jsme v domácnosti, připojí se. */
    suspend fun init() {
        if (!available) { _status.value = Status.UNAVAILABLE; return }
        val id = db.meta().get(KEY) ?: run { _status.value = Status.OFF; return }
        connect(id, uploadLocal = false)
    }

    fun joinLink(id: String): String = BuildConfig.JOIN_PAGE + "?h=" + id

    /** Založí novou domácnost z aktuálního košíku. Vrací odkaz pro pozvání. */
    suspend fun create(): String? {
        if (!available) return null
        val id = newId()
        db.meta().put(Meta(KEY, id))
        connect(id, uploadLocal = true)
        return joinLink(id)
    }

    /** Připojení podle odkazu nebo kódu. Vlastní položky košíku se přidají ke společným. */
    suspend fun join(linkOrCode: String): Boolean {
        if (!available) return false
        val id = parseId(linkOrCode) ?: return false
        if (id == _householdId.value) return true
        stop()
        db.meta().put(Meta(KEY, id))
        connect(id, uploadLocal = true)
        return true
    }

    suspend fun leave() {
        stop()
        db.meta().put(Meta(KEY, ""))
        _householdId.value = null
        _status.value = if (available) Status.OFF else Status.UNAVAILABLE
    }

    private suspend fun connect(id: String, uploadLocal: Boolean) {
        if (id.isBlank()) { _status.value = Status.OFF; return }
        _householdId.value = id
        _status.value = Status.CONNECTING
        try {
            val auth = FirebaseAuth.getInstance()
            if (auth.currentUser == null) auth.signInAnonymously().await()
            val r = database.getReference("households").child(id)
            root = r
            if (uploadLocal) {
                val updates = HashMap<String, Any?>()
                db.basket().snapshot().forEach { updates["basket/${it.uid}"] = it.toMap() }
                db.purchases().snapshot().forEach { updates["purchases/${it.uid}"] = it.toMap() }
                updates["createdAt"] = com.google.firebase.database.ServerValue.TIMESTAMP
                r.updateChildren(updates).await()
            }
            listen(r.child("basket")) { snap ->
                val items = snap.children.mapNotNull { c -> c.key?.let { basketFrom(it, c) } }
                scope.launch { db.basket().replaceAll(items) }
            }
            listen(r.child("purchases")) { snap ->
                val list = snap.children.mapNotNull { c -> c.key?.let { purchaseFrom(it, c) } }
                scope.launch { db.purchases().replaceAll(list) }
            }
            _status.value = Status.LIVE
        } catch (e: Exception) {
            _status.value = Status.ERROR
        }
    }

    private fun listen(ref: DatabaseReference, onData: (DataSnapshot) -> Unit) {
        val l = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) { _status.value = Status.LIVE; onData(snapshot) }
            override fun onCancelled(error: DatabaseError) { _status.value = Status.ERROR }
        }
        ref.addValueEventListener(l)
        listeners += ref to l
    }

    private fun stop() {
        listeners.forEach { (r, l) -> r.removeEventListener(l) }
        listeners.clear()
        root = null
    }

    // ---- Zápisy z aplikace (no-op mimo domácnost) ----
    fun put(i: BasketItem) { root?.child("basket")?.child(i.uid)?.setValue(i.toMap()) }
    fun remove(uid: String) { root?.child("basket")?.child(uid)?.removeValue() }
    fun putPurchases(list: List<Purchase>, removeBasket: List<String>) {
        val r = root ?: return
        val u = HashMap<String, Any?>()
        list.forEach { u["purchases/${it.uid}"] = it.toMap() }
        removeBasket.forEach { u["basket/$it"] = null }
        r.updateChildren(u)
    }
    fun removePurchase(uid: String) { root?.child("purchases")?.child(uid)?.removeValue() }

    companion object {
        private const val KEY = "householdId"

        fun newId(): String {
            val b = ByteArray(16); SecureRandom().nextBytes(b)
            return b.joinToString("") { "%02x".format(it) }
        }

        /** Vytáhne id z odkazu (…?h=ID, akcomat://join?h=ID) nebo vezme samotný kód. */
        fun parseId(s: String): String? {
            val t = s.trim()
            val fromUri = runCatching { Uri.parse(t).getQueryParameter("h") }.getOrNull()
                ?: Regex("[?&]h=([A-Za-z0-9_-]+)").find(t)?.groupValues?.get(1)
            val id = (fromUri ?: t).trim()
            return id.takeIf { it.matches(Regex("[A-Za-z0-9_-]{20,64}")) }
        }

        private fun BasketItem.toMap(): Map<String, Any?> = mapOf(
            "dealId" to dealId, "groupKey" to groupKey, "name" to name, "amount" to amount, "shop" to shop,
            "price" to price, "validTo" to validTo, "originalPrice" to originalPrice, "qty" to qty, "checked" to checked, "addedAt" to addedAt,
        )

        private fun Purchase.toMap(): Map<String, Any?> = mapOf(
            "groupKey" to groupKey, "name" to name, "shop" to shop, "price" to price, "qty" to qty, "date" to date,
        )

        private fun DataSnapshot.str(k: String) = child(k).value?.toString()
        private fun DataSnapshot.num(k: String) = (child(k).value as? Number)
        private fun DataSnapshot.bool(k: String) = child(k).value as? Boolean

        private fun basketFrom(uid: String, s: DataSnapshot): BasketItem? {
            val name = s.str("name") ?: return null
            return BasketItem(
                uid = uid, dealId = s.str("dealId"), groupKey = s.str("groupKey") ?: ("name-" + normalize(name)),
                name = name, amount = s.str("amount").orEmpty(), shop = s.str("shop") ?: "Kdekoli",
                price = s.num("price")?.toDouble(), validTo = s.num("validTo")?.toLong(),
                originalPrice = s.num("originalPrice")?.toDouble(),
                qty = s.num("qty")?.toInt() ?: 1, checked = s.bool("checked") ?: false,
                addedAt = s.num("addedAt")?.toLong() ?: System.currentTimeMillis(),
            )
        }

        private fun purchaseFrom(uid: String, s: DataSnapshot): Purchase? {
            val name = s.str("name") ?: return null
            return Purchase(
                uid = uid, groupKey = s.str("groupKey") ?: ("name-" + normalize(name)), name = name,
                shop = s.str("shop").orEmpty(), price = s.num("price")?.toDouble(), qty = s.num("qty")?.toInt() ?: 1,
                date = s.num("date")?.toLong() ?: 0L,
            )
        }
    }
}
