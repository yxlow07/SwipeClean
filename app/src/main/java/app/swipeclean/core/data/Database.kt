package app.swipeclean.core.data

import android.content.Context
import androidx.room3.AutoMigration
import androidx.room3.Dao
import androidx.room3.Database
import androidx.room3.Entity
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.Room
import androidx.room3.RoomDatabase
import androidx.room3.Upsert
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import app.swipeclean.core.faces.Face
import app.swipeclean.core.faces.FaceDao
import app.swipeclean.core.faces.FaceScan
import app.swipeclean.core.faces.Person
import app.swipeclean.core.faces.Rejection
import app.swipeclean.core.faces.Tag
import app.swipeclean.core.search.Look
import app.swipeclean.core.search.PageText
import app.swipeclean.core.search.SearchDao
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow

/** A photo the user swiped away. [trashedAt] stays null until Android has moved it to the trash. */
@Entity(tableName = "bin")
data class BinEntry(
    @PrimaryKey val mediaId: Long,
    val sizeBytes: Long,
    /** With [sizeBytes], proves a media ID still means the same photo before it is deleted. */
    val takenAt: Long,
    val stagedAt: Long,
    val trashedAt: Long? = null,
)

@Dao
interface BinDao {
    @Query("SELECT * FROM bin ORDER BY stagedAt DESC")
    fun observeAll(): Flow<List<BinEntry>>

    @Query("SELECT * FROM bin")
    suspend fun all(): List<BinEntry>

    @Upsert
    suspend fun upsert(entries: List<BinEntry>)

    @Query("UPDATE bin SET trashedAt = :at WHERE mediaId IN (:ids)")
    suspend fun markTrashed(ids: List<Long>, at: Long)

    @Query("DELETE FROM bin WHERE mediaId IN (:ids)")
    suspend fun remove(ids: List<Long>)
}

/** What the app learned by looking at a photo, so it only has to look once. */
@Entity(tableName = "features")
class Features(
    @PrimaryKey val mediaId: Long,
    val modifiedAt: Long,
    val hash: Long,
    val sharpness: Float,
    val embedding: ByteArray,
    /** A small grey copy, kept only for flat images such as screenshots. Otherwise empty. */
    val flat: ByteArray,
    /** Coarse colour of each part of the picture, ignoring brightness. */
    val colour: ByteArray,
)

data class Stamp(val mediaId: Long, val modifiedAt: Long)

@Dao
interface FeaturesDao {
    @Query("SELECT * FROM features")
    fun observeAll(): Flow<List<Features>>

    @Query("SELECT mediaId, modifiedAt FROM features")
    suspend fun stamps(): List<Stamp>

    @Query("SELECT CAST(TOTAL(LENGTH(embedding) + LENGTH(flat) + LENGTH(colour)) AS INTEGER) FROM features")
    suspend fun bytes(): Long

    @Query("DELETE FROM features")
    suspend fun clear()

    @Upsert
    suspend fun upsert(features: List<Features>)
}

// Version 2 adds the features table, version 3 the face tables, 4 the tags, 5 the search index. Never fall back to a destructive migration: it would
// erase the bin's records.
@Database(
    entities = [BinEntry::class, Features::class, Person::class, Face::class, Rejection::class, FaceScan::class, Tag::class, Look::class, PageText::class],
    version = 7,
    autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3), AutoMigration(from = 3, to = 4), AutoMigration(from = 4, to = 5), AutoMigration(from = 5, to = 6), AutoMigration(from = 6, to = 7)],
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun bin(): BinDao
    abstract fun features(): FeaturesDao
    abstract fun faces(): FaceDao
    abstract fun search(): SearchDao

    companion object {
        fun open(context: Context): AppDatabase = Room
            .databaseBuilder<AppDatabase>(context, context.getDatabasePath("swipeclean.db").absolutePath)
            .setDriver(BundledSQLiteDriver())
            .setQueryCoroutineContext(Dispatchers.IO)
            .build()
    }
}
