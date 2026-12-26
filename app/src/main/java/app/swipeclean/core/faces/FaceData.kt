package app.swipeclean.core.faces

import androidx.room3.ColumnInfo
import androidx.room3.Dao
import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.Update
import androidx.room3.Upsert
import app.swipeclean.core.data.Stamp
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "person")
data class Person(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** The N in "Face N". Given once a person has enough faces to be listed. */
    val number: Int? = null,
    val name: String? = null,
    val hidden: Boolean = false,
    val coverFaceId: Long? = null,
    /** Starred: pinned above everyone else. */
    @ColumnInfo(defaultValue = "0") val favourite: Boolean = false,
)

@Entity(tableName = "face", indices = [Index("mediaId"), Index("personId")])
class Face(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val mediaId: Long,
    /** The box, in fractions of the upright picture. */
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val score: Float,
    /** Width as a fraction of the longer side of the photo. */
    val size: Float,
    val embedding: ByteArray,
    val personId: Long,
    /** File name of the small square picture of this face, written before the row is. */
    val crop: String,
    /** You said who this is. */
    val byHand: Boolean = false,
    /** When it became this person's. Zero for faces from before this was noted. */
    @ColumnInfo(defaultValue = "0") val addedAt: Long = 0,
    /** Put where it is by the last rescan. */
    @ColumnInfo(defaultValue = "0") val fresh: Boolean = false,
)

/** "This face is not that person." */
@Entity(tableName = "rejection", primaryKeys = ["faceId", "personId"])
data class Rejection(val faceId: Long, val personId: Long)

/** "This person is in that photo", said by you. It needs no face to have been found. */
@Entity(tableName = "tag", primaryKeys = ["mediaId", "personId"], indices = [Index("personId")])
data class Tag(
    val mediaId: Long,
    val personId: Long,
    /** Whether their face has been searched for in this photo. */
    @ColumnInfo(defaultValue = "0") val looked: Boolean = false,
    /** When you said so. */
    @ColumnInfo(defaultValue = "0") val addedAt: Long = 0,
)

/** A photo that has been looked at, with or without faces in it. */
@Entity(tableName = "face_scan")
data class FaceScan(@PrimaryKey val mediaId: Long, val modifiedAt: Long)

data class FaceCount(val personId: Long, val faces: Int)

/** A face without its embedding, which is all a screen needs. */
data class FaceRef(val id: Long, val mediaId: Long, val personId: Long, val score: Float, val size: Float, val crop: String, val byHand: Boolean = false, val addedAt: Long = 0, val fresh: Boolean = false)

@Dao
interface FaceDao {
    @Query("SELECT * FROM person")
    fun observePeople(): Flow<List<Person>>

    @Query("SELECT id, mediaId, personId, score, size, crop, byHand, addedAt, fresh FROM face")
    fun observeFaces(): Flow<List<FaceRef>>

    @Query("SELECT * FROM person")
    suspend fun people(): List<Person>

    /** Read from the index alone, so the embeddings stay on disk. */
    @Query("SELECT personId, COUNT(*) AS faces FROM face GROUP BY personId")
    suspend fun counts(): List<FaceCount>

    @Query("UPDATE face SET byHand = 1 WHERE personId IN (:people)")
    suspend fun lock(people: List<Long>)

    @Query("SELECT * FROM face")
    suspend fun faces(): List<Face>

    @Query("SELECT crop FROM face WHERE mediaId IN (:mediaIds)")
    suspend fun cropsOf(mediaIds: List<Long>): List<String>

    @Query("SELECT * FROM face WHERE mediaId = :mediaId")
    suspend fun facesOf(mediaId: Long): List<Face>

    @Query("SELECT * FROM rejection")
    suspend fun rejections(): List<Rejection>

    @Query("SELECT mediaId, modifiedAt FROM face_scan")
    suspend fun stamps(): List<Stamp>

    @Insert
    suspend fun insert(face: Face): Long

    @Insert
    suspend fun insert(person: Person): Long

    @Update
    suspend fun update(person: Person)

    @Upsert
    suspend fun upsert(scan: FaceScan)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun reject(rejections: List<Rejection>)

    @Query("DELETE FROM rejection WHERE faceId IN (:faceIds) AND personId = :personId")
    suspend fun unreject(faceIds: List<Long>, personId: Long)

    @Query("UPDATE face SET personId = :personId, byHand = :byHand, addedAt = :at, fresh = 0 WHERE id IN (:faceIds)")
    suspend fun assign(faceIds: List<Long>, personId: Long, byHand: Boolean, at: Long)

    @Query("UPDATE face SET fresh = 0")
    suspend fun clearFresh()

    @Query("UPDATE face SET fresh = 1 WHERE id IN (:faceIds)")
    suspend fun markFresh(faceIds: List<Long>)

    @Query("UPDATE face SET personId = :personId, addedAt = :at WHERE id IN (:faceIds)")
    suspend fun regroup(faceIds: List<Long>, personId: Long, at: Long)

    @Query("DELETE FROM face WHERE id IN (:faceIds)")
    suspend fun deleteFaces(faceIds: List<Long>)

    @Query("DELETE FROM rejection WHERE faceId IN (:faceIds)")
    suspend fun deleteRejections(faceIds: List<Long>)

    @Query("DELETE FROM face_scan WHERE mediaId IN (:mediaIds)")
    suspend fun deleteScans(mediaIds: List<Long>)

    @Query("SELECT * FROM face WHERE personId = :personId")
    suspend fun facesFor(personId: Long): List<Face>

    @Query("UPDATE tag SET looked = 1 WHERE mediaId = :mediaId AND personId = :personId")
    suspend fun markLooked(mediaId: Long, personId: Long)

    @Query("UPDATE tag SET looked = 0 WHERE personId = :personId")
    suspend fun lookAgain(personId: Long)

    @Query("UPDATE tag SET looked = 0 WHERE mediaId = :mediaId")
    suspend fun lookAgainAt(mediaId: Long)

    @Query("UPDATE tag SET looked = 0")
    suspend fun lookAgainEverywhere()

    /** Frees the faces of nobody in particular who have only the one, however they got there. */
    @Query(
        "UPDATE face SET byHand = 0 WHERE personId IN (SELECT id FROM person WHERE name IS NULL AND hidden = 0 AND favourite = 0) " +
            "AND (SELECT COUNT(*) FROM face AS f WHERE f.personId = face.personId) = 1 " +
            "AND NOT EXISTS (SELECT 1 FROM tag WHERE tag.mediaId = face.mediaId AND tag.personId = face.personId) " +
            // "Not this person" put it where it waits, and it stays there.
            "AND id NOT IN (SELECT faceId FROM rejection)",
    )
    suspend fun releaseSingles()

    @Query("SELECT * FROM tag")
    fun observeTags(): Flow<List<Tag>>

    @Query("SELECT * FROM tag")
    suspend fun tags(): List<Tag>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun tag(tags: List<Tag>)

    @Query("DELETE FROM tag WHERE personId = :personId AND mediaId IN (:mediaIds)")
    suspend fun untag(mediaIds: List<Long>, personId: Long)

    /** Photos [into] is already tagged in are left for [dropTagsOf]. */
    @Query("UPDATE OR IGNORE tag SET personId = :into WHERE personId = :from")
    suspend fun moveTags(from: Long, into: Long)

    @Query("DELETE FROM tag WHERE personId = :personId")
    suspend fun dropTagsOf(personId: Long)

    @Query("DELETE FROM tag WHERE mediaId IN (:mediaIds)")
    suspend fun deleteTags(mediaIds: List<Long>)

    @Query("DELETE FROM tag")
    suspend fun clearTags()

    @Query("DELETE FROM person")
    suspend fun clearPeople()

    @Query("DELETE FROM face")
    suspend fun clearFaces()

    @Query("DELETE FROM rejection")
    suspend fun clearRejections()

    @Query("DELETE FROM face_scan")
    suspend fun clearScans()

    @Query("DELETE FROM person WHERE id = :id")
    suspend fun deletePerson(id: Long)

    /** Drops people nobody named or numbered once they have no faces left. */
    @Query(
        "DELETE FROM person WHERE number IS NULL AND name IS NULL AND hidden = 0 AND favourite = 0 " +
            "AND id NOT IN (SELECT personId FROM face) AND id NOT IN (SELECT personId FROM tag)",
    )
    suspend fun prunePeople()
}
