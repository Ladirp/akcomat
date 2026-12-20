package cz.akcomat.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/** Jedna akční nabídka (jeden obchod, jedna cena). */
@Entity(tableName = "deals", indices = [Index("groupId"), Index("shop")])
data class Deal(
    @PrimaryKey val id: String,
    /** Skupina = stejný výrobek napříč obchody (Kupi produkt), u Rohlíku "rohlik-<id>". */
    val groupId: String,
    val productId: String?,
    val productSlug: String?,
    val name: String,
    val amount: String,
    val shop: String,
    val price: Double,
    val unitPrice: String,
    val discountPct: Int?,
    val originalPrice: Double?,
    val validFrom: Long?,
    val validTo: Long?,
    val validityText: String,
    val note: String,
    val club: String,
    val imageUrl: String?,
    val url: String,
    val category: String,
    val graphKey: String?,
)

/** Položka v košíku (nákupním seznamu). */
@Entity(tableName = "basket")
data class BasketItem(
    @PrimaryKey val uid: String = java.util.UUID.randomUUID().toString(),
    val dealId: String?,
    val groupKey: String,
    val name: String,
    val amount: String,
    val shop: String,
    val price: Double?,
    val validTo: Long?,
    val qty: Int = 1,
    val checked: Boolean = false,
    val addedAt: Long = System.currentTimeMillis(),
)

/** Záznam o nákupu – z toho se aplikace učí, co a jak často se kupuje. */
@Entity(tableName = "purchases", indices = [Index("groupKey")])
data class Purchase(
    @PrimaryKey val uid: String = java.util.UUID.randomUUID().toString(),
    val groupKey: String,
    val name: String,
    val shop: String,
    val price: Double?,
    val qty: Int,
    val date: Long,
)

@Entity(tableName = "meta")
data class Meta(@PrimaryKey val key: String, val value: String)

@Dao
interface DealDao {
    @Query("SELECT * FROM deals ORDER BY name")
    fun all(): Flow<List<Deal>>

    @Query("SELECT * FROM deals WHERE groupId = :groupId ORDER BY price")
    suspend fun byGroup(groupId: String): List<Deal>

    @Query("SELECT COUNT(*) FROM deals")
    suspend fun count(): Int

    @Query("DELETE FROM deals WHERE id LIKE :prefix || '%'")
    suspend fun deleteSource(prefix: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(d: List<Deal>)

    @Transaction
    suspend fun replaceSource(prefix: String, d: List<Deal>) {
        deleteSource(prefix)
        insertAll(d)
    }
}

@Dao
interface BasketDao {
    @Query("SELECT * FROM basket ORDER BY shop, checked, addedAt")
    fun all(): Flow<List<BasketItem>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(i: BasketItem)

    @Update
    suspend fun update(i: BasketItem)

    @Query("DELETE FROM basket WHERE uid = :uid")
    suspend fun delete(uid: String)

    @Query("SELECT * FROM basket")
    suspend fun snapshot(): List<BasketItem>

    @Query("DELETE FROM basket")
    suspend fun clear()

    @Transaction
    suspend fun replaceAll(items: List<BasketItem>) {
        clear()
        items.forEach { insert(it) }
    }

    @Query("SELECT * FROM basket WHERE checked = 1")
    suspend fun checked(): List<BasketItem>

    @Query("DELETE FROM basket WHERE checked = 1")
    suspend fun deleteChecked()

    @Query("SELECT * FROM basket WHERE dealId = :dealId LIMIT 1")
    suspend fun byDeal(dealId: String): BasketItem?
}

@Dao
interface PurchaseDao {
    @Query("SELECT * FROM purchases ORDER BY date DESC")
    fun all(): Flow<List<Purchase>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(p: List<Purchase>)

    @Query("DELETE FROM purchases WHERE uid = :uid")
    suspend fun delete(uid: String)

    @Query("SELECT * FROM purchases")
    suspend fun snapshot(): List<Purchase>

    @Query("DELETE FROM purchases")
    suspend fun clear()

    @Transaction
    suspend fun replaceAll(p: List<Purchase>) {
        clear()
        insertAll(p)
    }
}

@Dao
interface MetaDao {
    @Query("SELECT value FROM meta WHERE `key` = :key")
    suspend fun get(key: String): String?

    @Query("SELECT value FROM meta WHERE `key` = :key")
    fun observe(key: String): Flow<String?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(m: Meta)
}

@Database(entities = [Deal::class, BasketItem::class, Purchase::class, Meta::class], version = 2, exportSchema = false)
abstract class AppDb : RoomDatabase() {
    abstract fun deals(): DealDao
    abstract fun basket(): BasketDao
    abstract fun purchases(): PurchaseDao
    abstract fun meta(): MetaDao

    companion object {
        @Volatile private var inst: AppDb? = null
        fun get(ctx: Context): AppDb = inst ?: synchronized(this) {
            inst ?: Room.databaseBuilder(ctx.applicationContext, AppDb::class.java, "akcomat.db")
                .fallbackToDestructiveMigration()
                .build().also { inst = it }
        }
    }
}
