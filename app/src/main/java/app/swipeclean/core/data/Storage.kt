package app.swipeclean.core.data

import android.content.Context
import java.io.File

private const val LARGEST = 6

/** How much of the app's data one thing takes. */
data class Use(val name: String, val bytes: Long)

/** The app's data by kind, then its largest single files, to show where the space went. */
data class StorageUse(val kinds: List<Use>, val largest: List<Use>)

fun storageUse(context: Context): StorageUse = storageUse(context.dataDir)

fun storageUse(root: File): StorageUse {
    val files = root.walk().filter { it.isFile }
        .map { Use(it.relativeTo(root).invariantSeparatorsPath, it.length()) }
        .toList()
    val kinds = files.groupBy { kindOf(it.name) }
        .map { (kind, theirs) -> Use(kind, theirs.sumOf { it.bytes }) }
        .sortedByDescending { it.bytes }
    return StorageUse(kinds, files.sortedByDescending { it.bytes }.take(LARGEST))
}

private fun kindOf(path: String): String = when {
    path.startsWith("files/faces/") -> "Face pictures"
    path.startsWith("databases/") -> "Names and indexes"
    path.startsWith("cache/") || path.startsWith("code_cache/") -> "Cache"
    else -> "Other"
}
