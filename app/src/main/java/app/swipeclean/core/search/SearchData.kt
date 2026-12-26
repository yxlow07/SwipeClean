package app.swipeclean.core.search

import androidx.room3.Dao
import androidx.room3.Entity
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.Upsert
import app.swipeclean.core.data.Stamp
import kotlinx.coroutines.flow.Flow

/** What a photo shows, as numbers. Empty when the photo could not be read. */
@Entity(tableName = "look")
class Look(@PrimaryKey val mediaId: Long, val modifiedAt: Long, val embedding: ByteArray)

/** The text found in a photo, often none. */
@Entity(tableName = "ocr")
class PageText(@PrimaryKey val mediaId: Long, val modifiedAt: Long, val text: String)

@Dao
interface SearchDao {
    @Query("SELECT mediaId, modifiedAt FROM look")
    suspend fun looked(): List<Stamp>

    @Query("SELECT mediaId, modifiedAt FROM ocr")
    suspend fun read(): List<Stamp>

    @Query(
        "SELECT CAST((SELECT TOTAL(LENGTH(embedding)) FROM look) + " +
            "(SELECT TOTAL(LENGTH(CAST(text AS BLOB))) FROM ocr) AS INTEGER)",
    )
    suspend fun bytes(): Long

    @Query("DELETE FROM look")
    suspend fun clearLooks()

    @Query("DELETE FROM ocr")
    suspend fun clearTexts()

    @Query("SELECT * FROM look")
    suspend fun looks(): List<Look>

    @Query("SELECT * FROM ocr WHERE text != ''")
    suspend fun texts(): List<PageText>

    @Query("SELECT COUNT(*) FROM look")
    fun lookedCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM ocr")
    fun readCount(): Flow<Int>

    @Upsert
    suspend fun saveLooks(looks: List<Look>)

    @Upsert
    suspend fun saveTexts(texts: List<PageText>)

    @Query("DELETE FROM look WHERE mediaId IN (:ids)")
    suspend fun forgetLooks(ids: List<Long>)

    @Query("DELETE FROM ocr WHERE mediaId IN (:ids)")
    suspend fun forgetTexts(ids: List<Long>)
}
