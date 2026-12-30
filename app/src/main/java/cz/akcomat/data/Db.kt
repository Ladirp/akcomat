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
    val originalPrice: Double? = null,
    val qty: Int = 1,
    val checked: Boolean = false,
    val addedAt: Long = System.currentTimeMillis(),
    /** Kdy se položka naposledy změnila – podle toho se slučují změny z více telefonů. */
    @androidx.room.ColumnInfo(defaultValue = "0") val updatedAt: Long = System.currentTimeMillis(),
)

/** Smazaná položka košíku/historie – aby se smazání přeneslo i do druhého telefonu. */
@Entity(tableName = "tombstones")
data class Tombstone(@PrimaryKey val uid: String, val at: Long = System.currentTimeMillis())

@Dao
interface TombstoneDao {
    @Query("SELECT * FROM tombstones")
    suspend fun all(): List<Tombstone>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(t: List<Tombstone>)

    @Query("DELETE FROM tombstones WHERE at < :before")
    suspend fun prune(before: Long)
}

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

/** Hlídaný výrobek (key = groupId z akcí) nebo hlídané slovo (key = "kw-<slovo>"). */
@Entity(tableName = "watches")
data class Watch(
    @PrimaryKey val key: String,
    val name: String,
    val keyword: Boolean,
    val addedAt: Long = System.currentTimeMillis(),
)

/** Akce, o kterých už přišlo upozornění. */
@Entity(tableName = "notified")
data class Notified(@PrimaryKey val dealId: String, val at: Long = System.currentTimeMillis())

/** Uložená historie cen z Kupi.cz, ať se graf nestahuje pořád dokola. */
@Entity(tableName = "stats")
data class StatsRow(
    @PrimaryKey val key: String,
    val unit: String,
    val lowest: Double?,
    val avgAction: Double?,
    val regular: Double?,
    val actionShare: Double,
    val days: Int,
    val fetchedAt: Long,
)

@Dao
interface WatchDao {
    @Query("SELECT * FROM watches ORDER BY addedAt DESC")
    fun all(): Flow<List<Watch>>

    @Query("SELECT * FROM watches")
    suspend fun snapshot(): List<Watch>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(w: Watch)

    @Query("DELETE FROM watches WHERE `key` = :key")
    suspend fun delete(key: String)

    @Query("SELECT dealId FROM notified")
    suspend fun notifiedIds(): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun markNotified(n: List<Notified>)

    @Query("DELETE FROM notified WHERE at < :before")
    suspend fun pruneNotified(before: Long)
}

@Dao
interface StatsDao {
    @Query("SELECT * FROM stats WHERE `key` = :key")
    suspend fun get(key: String): StatsRow?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(r: StatsRow)
}

@Entity(tableName = "meta")
data class Meta(@PrimaryKey val key: String, val value: String)

@Dao
interface DealDao {
    @Query("SELECT * FROM deals ORDER BY name")
    fun all(): Flow<List<Deal>>

    @Query("SELECT * FROM deals WHERE groupId = :groupId ORDER BY price")
    suspend fun byGroup(groupId: String): List<Deal>

    @Query("SELECT * FROM deals")
    suspend fun snapshot(): List<Deal>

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

@Database(
    entities = [Deal::class, BasketItem::class, Purchase::class, Meta::class, Watch::class, Notified::class, StatsRow::class, Tombstone::class],
    version = 4, exportSchema = false
)
abstract class AppDb : RoomDatabase() {
    abstract fun deals(): DealDao
    abstract fun basket(): BasketDao
    abstract fun purchases(): PurchaseDao
    abstract fun meta(): MetaDao
    abstract fun watches(): WatchDao
    abstract fun stats(): StatsDao
    abstract fun tombstones(): TombstoneDao

    companion object {
        /** ver.0.11: synchronizace přes GitHub – košík zůstane zachovaný. */
        private val MIGRATION_3_4 = object : androidx.room.migration.Migration(3, 4) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `basket` ADD COLUMN `updatedAt` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("CREATE TABLE IF NOT EXISTS `tombstones` (`uid` TEXT NOT NULL, `at` INTEGER NOT NULL, PRIMARY KEY(`uid`))")
            }
        }

        @Volatile private var inst: AppDb? = null
        fun get(ctx: Context): AppDb = inst ?: synchronized(this) {
            inst ?: Room.databaseBuilder(ctx.applicationContext, AppDb::class.java, "akcomat.db")
                .addMigrations(MIGRATION_3_4)
                .fallbackToDestructiveMigration()
                .build().also { inst = it }
        }
    }
}
