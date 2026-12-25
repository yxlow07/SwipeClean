package app.swipeclean.core.faces

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.ColorSpace
import android.graphics.ImageDecoder
import app.swipeclean.core.media.MediaItem
import java.util.UUID
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Long side of the picture faces are looked for in. Thumbnails are too small for group photos. */
private const val LOOK_PX = 1280
private const val CROP_PX = 192
/** How much of its surroundings a crop takes in. */
private const val CROP_MARGIN = 1.4f
private const val BATCH = 4
/** After fewer new faces than this, placing them one by one is good enough. */
private const val REGROUP_AFTER = 100

/** Looks for faces in photos that are new or changed, and groups them as it goes. */
class FaceScanner(
    private val resolver: ContentResolver,
    private val store: FaceStore,
    private val createModels: () -> FaceModels,
) {
    private val dao = store.dao

    /** Those of [photos] not looked at yet in their present form. */
    suspend fun pending(photos: List<MediaItem>): List<MediaItem> {
        val known = dao.stamps().associate { it.mediaId to it.modifiedAt }
        return photos.filter { !it.isVideo && known[it.id] != it.modifiedAt }
    }

    suspend fun scan(photos: List<MediaItem>, onProgress: suspend (done: Int, total: Int) -> Unit) =
        withContext(Dispatchers.Default) {
            val todo = pending(photos)
            if (todo.isEmpty()) {
                // A run that was stopped just before this step still owes it.
                if (store.unsortedFaces() >= REGROUP_AFTER) store.regroup()
                return@withContext
            }
            onProgress(0, todo.size)
            val models = createModels()
            var matcher: Matcher? = null
            var seen = -1
            var done = 0
            for (batch in todo.chunked(BATCH)) {
                currentCoroutineContext().ensureActive()
                // Pictures decode in parallel; the models are not thread safe, so they take turns.
                val pictures = coroutineScope { batch.map { async(Dispatchers.IO) { it to decode(it) } }.awaitAll() }
                val found = pictures.map { (photo, picture) -> Triple(photo, picture, picture?.let(models::find).orEmpty()) }
                store.writing {
                    // You may have renamed or moved someone since the last batch.
                    if (matcher == null || seen != store.edits) {
                        seen = store.edits
                        matcher = Matcher(store.vectors())
                    }
                    for ((photo, picture, faces) in found) save(photo, picture, faces, matcher!!)
                    store.number()
                    store.addUnsorted(found.sumOf { it.third.size })
                }
                done += batch.size
                onProgress(done, todo.size)
            }
            // Placing one at a time depends on the order, so finish by looking at everything.
            if (store.unsortedFaces() >= REGROUP_AFTER) store.regroup()
        }

    private suspend fun save(photo: MediaItem, picture: Bitmap?, found: List<FoundFace>, matcher: Matcher) {
        val old = dao.facesOf(photo.id)
        val rejected = if (old.isEmpty()) emptyList() else dao.rejections()
        // The photo was edited: what you said about the same face still holds.
        val faces = found.map { face -> face to old.firstOrNull { overlap(it, face) > 0.5f } }
        // A person is in a photo once. Faces already known keep theirs, then the surest
        // likeness chooses first, so that a look-alike cannot take someone's place.
        val here = faces.mapNotNullTo(HashSet()) { it.second?.personId }
        for ((face, before) in faces.sortedByDescending { matcher.closest(it.first.embedding) }) {
            val banned = rejected.filter { it.faceId == before?.id }.map { it.personId }.toSet()
            val vector = FaceVector(0, face.embedding, owner = before?.takeIf { it.byHand }?.personId, banned = banned)
            val person = if (before != null) before.personId else matcher.place(vector, here) { dao.insert(Person()) }
            here += person
            val crop = "${UUID.randomUUID()}.jpg"
            if (picture != null) saveCrop(picture, face, crop)
            val id = dao.insert(
                Face(
                    mediaId = photo.id,
                    left = face.left,
                    top = face.top,
                    right = face.right,
                    bottom = face.bottom,
                    score = face.score,
                    size = face.size,
                    embedding = face.embedding.toBytes(),
                    personId = person,
                    crop = crop,
                    byHand = before?.byHand == true,
                ),
            )
            dao.reject(banned.map { Rejection(id, it) })
        }
        if (old.isNotEmpty()) {
            val ids = old.map { it.id }
            dao.deleteFaces(ids)
            dao.deleteRejections(ids)
            old.forEach { store.crop(it.crop).delete() }
        }
        // A picture that cannot be read is not tried again until it changes.
        dao.upsert(FaceScan(photo.id, photo.modifiedAt))
    }

    /** Upright, as it is seen, and no larger than needed. */
    private fun decode(photo: MediaItem): Bitmap? = runCatching {
        val bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, photo.uri)) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB))
            val scale = LOOK_PX.toFloat() / max(info.size.width, info.size.height)
            if (scale < 1f) {
                decoder.setTargetSize(
                    (info.size.width * scale).roundToInt().coerceAtLeast(1),
                    (info.size.height * scale).roundToInt().coerceAtLeast(1),
                )
            }
        }
        if (bitmap.config == Bitmap.Config.ARGB_8888) bitmap else bitmap.copy(Bitmap.Config.ARGB_8888, false)
    }.getOrNull()

    private fun saveCrop(picture: Bitmap, face: FoundFace, name: String) {
        val box = squareAround(
            face.left * picture.width,
            face.top * picture.height,
            face.right * picture.width,
            face.bottom * picture.height,
            picture.width,
            picture.height,
        )
        val square = Bitmap.createBitmap(picture, box.left, box.top, box.side, box.side)
        val small = Bitmap.createScaledBitmap(square, CROP_PX, CROP_PX, true)
        store.crop(name).outputStream().use { small.compress(Bitmap.CompressFormat.JPEG, 85, it) }
    }

    /** Share of the area covered by either box that both cover. */
    private fun overlap(a: Face, b: FoundFace): Float {
        val width = (min(a.right, b.right) - max(a.left, b.left)).coerceAtLeast(0f)
        val height = (min(a.bottom, b.bottom) - max(a.top, b.top)).coerceAtLeast(0f)
        val both = width * height
        val either = (a.right - a.left) * (a.bottom - a.top) + (b.right - b.left) * (b.bottom - b.top) - both
        return if (either <= 0f) 0f else both / either
    }
}

data class Square(val left: Int, val top: Int, val side: Int)

/** A square centred on the face with some room round it, kept inside the picture. */
fun squareAround(left: Float, top: Float, right: Float, bottom: Float, width: Int, height: Int): Square {
    val side = (max(right - left, bottom - top) * CROP_MARGIN).roundToInt().coerceIn(1, min(width, height))
    val x = ((left + right) / 2 - side / 2f).roundToInt().coerceIn(0, width - side)
    val y = ((top + bottom) / 2 - side / 2f).roundToInt().coerceIn(0, height - side)
    return Square(x, y, side)
}
