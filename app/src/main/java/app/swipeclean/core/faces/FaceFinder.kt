package app.swipeclean.core.faces

import android.content.ContentResolver
import app.swipeclean.core.media.MediaItem
import app.swipeclean.core.media.decodeUpright
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Looked at larger than in a scan, so that small faces have something to show. */
private const val SEARCH_PX = 2560
/** Being told they are there, this much less likeness than grouping asks for is enough. */
private const val TOLD_MARGIN = 0.05f

/** Finds the face of someone you said is in a photo, by what their other faces look like. */
class FaceFinder(
    private val resolver: ContentResolver,
    private val store: FaceStore,
    private val createModels: () -> FaceModels,
) {
    /** Goes through the tags not searched yet, for those of [photos] that can be seen. */
    suspend fun find(photos: Map<Long, MediaItem>, threshold: Float) = withContext(Dispatchers.Default) {
        var models: FaceModels? = null
        for (tag in store.dao.tags()) {
            currentCoroutineContext().ensureActive()
            val photo = photos[tag.mediaId]
            if (tag.looked || photo == null || photo.isVideo) continue
            val known = store.dao.facesOf(tag.mediaId).any { it.personId == tag.personId }
            val picture = if (known) null else runCatching { resolver.decodeUpright(photo.uri, SEARCH_PX) }.getOrNull()
            if (picture == null) {
                store.writing { store.dao.markLooked(tag.mediaId, tag.personId) }
                continue
            }
            val found = (models ?: createModels().also { models = it }).search(picture)
            store.claim(tag.mediaId, tag.personId, found, threshold - TOLD_MARGIN) { face, file ->
                saveCrop(picture, face.left, face.top, face.right, face.bottom, file)
            }
        }
    }
}
