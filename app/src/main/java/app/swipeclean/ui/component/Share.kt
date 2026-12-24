package app.swipeclean.ui.component

import android.content.ClipData
import android.content.Context
import android.content.Intent
import app.swipeclean.core.media.MediaItem

/** Android's share sheet. The receiving app may read just these files. */
fun Context.share(items: List<MediaItem>) {
    val uris = ArrayList(items.map { it.uri })
    if (uris.isEmpty()) return
    val send = Intent(if (uris.size == 1) Intent.ACTION_SEND else Intent.ACTION_SEND_MULTIPLE).apply {
        type = when {
            items.all { it.isVideo } -> "video/*"
            items.none { it.isVideo } -> "image/*"
            else -> "*/*"
        }
        if (uris.size == 1) putExtra(Intent.EXTRA_STREAM, uris[0]) else putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
        clipData = ClipData.newRawUri(null, uris[0]).apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } }
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    startActivity(Intent.createChooser(send, null))
}
