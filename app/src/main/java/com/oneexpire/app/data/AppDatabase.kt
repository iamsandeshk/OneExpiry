package com.oneexpire.app.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.Update
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

class Converters {
    @TypeConverter fun photosToString(photos: List<String>): String = photos.joinToString("\n")
    @TypeConverter fun stringToPhotos(value: String): List<String> = value.split("\n").filter { it.isNotEmpty() }
}

@Dao
interface ItemDao {
    @Query("SELECT * FROM items WHERE finishedAt IS NULL ORDER BY expiryEpochDay, name COLLATE NOCASE")
    fun observeActive(): Flow<List<Item>>

    @Query("SELECT * FROM items WHERE finishedAt IS NOT NULL ORDER BY finishedAt DESC")
    fun observeFinished(): Flow<List<Item>>

    @Query("SELECT * FROM items WHERE id = :id")
    fun observe(id: Long): Flow<Item?>

    @Query("SELECT * FROM items WHERE id = :id")
    suspend fun get(id: Long): Item?

    @Query("SELECT * FROM items WHERE finishedAt IS NULL")
    suspend fun active(): List<Item>

    @Query("SELECT * FROM items")
    suspend fun all(): List<Item>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: Item): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<Item>)

    @Update
    suspend fun update(item: Item)

    @Query("UPDATE items SET snoozeUntil = :until WHERE id = :id")
    suspend fun setSnooze(id: Long, until: Long?)

    @Query("UPDATE items SET finishedAt = :at, snoozeUntil = NULL WHERE id = :id")
    suspend fun setFinished(id: Long, at: Long?)

    @Query("UPDATE items SET categoryId = :to WHERE categoryId = :from")
    suspend fun moveCategory(from: Long, to: Long)

    @Delete
    suspend fun delete(item: Item)

    @Query("DELETE FROM items")
    suspend fun clear()
}

@Dao
interface CategoryDao {
    @Query("SELECT * FROM categories ORDER BY position, id")
    fun observeAll(): Flow<List<Category>>

    @Query("SELECT * FROM categories ORDER BY position, id")
    suspend fun all(): List<Category>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(category: Category): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(categories: List<Category>)

    @Update
    suspend fun update(category: Category)

    @Delete
    suspend fun delete(category: Category)

    @Query("DELETE FROM categories")
    suspend fun clear()
}

@Database(entities = [Item::class, Category::class], version = 1)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun items(): ItemDao
    abstract fun categories(): CategoryDao

    companion object {
        /** Fixed ids so label scanning can suggest a built-in category. */
        const val CAT_GROCERIES = 1L
        const val CAT_HEALTH = 2L
        const val CAT_VEHICLE = 3L
        const val CAT_ELECTRONICS = 4L
        const val CAT_DOCUMENTS = 5L
        const val CAT_INSURANCE = 6L
        const val CAT_BEAUTY = 7L
        const val CAT_SUBSCRIPTIONS = 8L
        const val CAT_OTHER = 9L

        val DEFAULTS = listOf(
            Category(CAT_GROCERIES, "Groceries", "basket", 1),
            Category(CAT_HEALTH, "Healthcare", "pill", 2),
            Category(CAT_VEHICLE, "Vehicle", "car", 3),
            Category(CAT_ELECTRONICS, "Electronics", "phone", 4),
            Category(CAT_DOCUMENTS, "Documents", "doc", 5),
            Category(CAT_INSURANCE, "Insurance", "shield", 6),
            Category(CAT_BEAUTY, "Personal care", "sparkle", 7),
            Category(CAT_SUBSCRIPTIONS, "Subscriptions", "repeat", 8),
            // Large position keeps "Other" after custom categories.
            Category(CAT_OTHER, "Other", "box", 1000),
        )

        @Volatile private var instance: AppDatabase? = null

        fun get(context: Context): AppDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, "oneexpire.db")
                .addCallback(object : Callback() {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        DEFAULTS.forEach {
                            db.execSQL(
                                "INSERT INTO categories (id, name, icon, position) VALUES (?, ?, ?, ?)",
                                arrayOf<Any>(it.id, it.name, it.icon, it.position),
                            )
                        }
                    }
                })
                .build().also { instance = it }
        }
    }
}
