package app.swipeclean.core.data

import android.content.Context
import android.content.pm.ApplicationInfo
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import app.swipeclean.core.faces.SAME_PERSON
import app.swipeclean.core.media.PersonSort
import app.swipeclean.core.media.SortOrder
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

enum class ThemeMode(val label: String) {
    System("System"), Light("Light"), Dark("Dark"), Black("Black"), Wallpaper("Wallpaper")
}

enum class Accent(val label: String) {
    Cobalt("Cobalt"), Teal("Teal"), Plum("Plum"), Amber("Amber")
}

private val retentionChoices = listOf(3, 7, 14, 28)

/** Debug builds also offer zero, meaning one minute, to test expiry. */
fun retentionChoices(debuggable: Boolean): List<Int> = if (debuggable) listOf(0) + retentionChoices else retentionChoices

/** The smallest face shown under People, as a fraction of the photo's longer side. */
val FACE_SIZES = 0.025f..0.15f

/** How alike faces must be to count as one person: low groups more readily. */
val FACE_MATCHES = 0.25f..0.45f

data class Settings(
    val theme: ThemeMode = ThemeMode.System,
    val accent: Accent = Accent.Cobalt,
    val retentionDays: Int = 14,
    val sort: SortOrder = SortOrder.Newest,
    val gridColumns: Int = 3,
    val albumColumns: Int = 2,
    val minFaceSize: Float = 0.04f,
    val faceMatch: Float = SAME_PERSON,
    /** A person's page shows their faces instead of whole photos. */
    val personFaces: Boolean = false,
    val personSort: PersonSort = PersonSort.Newest,
)

/** A setting from before the default was tightened is only kept if it was stricter still. */
fun faceMatchFrom(saved: Float?, older: Float?): Float = saved ?: maxOf(older ?: SAME_PERSON, SAME_PERSON)

private val Context.store by preferencesDataStore("settings")

private val themeKey = stringPreferencesKey("theme")
private val accentKey = stringPreferencesKey("accent")
private val retentionKey = intPreferencesKey("retention_days")
private val sortKey = stringPreferencesKey("sort")
private val columnsKey = intPreferencesKey("grid_columns")
private val albumColumnsKey = intPreferencesKey("album_columns")
private val faceSizeKey = floatPreferencesKey("min_face_size")
private val faceMatchKey = floatPreferencesKey("face_match_2")
/** Every save wrote this, so it holds the old default for people who never moved the slider. */
private val looserFaceMatchKey = floatPreferencesKey("face_match")
private val personFacesKey = booleanPreferencesKey("person_faces")
private val personSortKey = stringPreferencesKey("person_sort")
private val likesKey = stringSetPreferencesKey("likes")
private val likedFromKey = stringSetPreferencesKey("liked_from")
private val faceAlbumsKey = stringSetPreferencesKey("face_albums")
private val searchKey = booleanPreferencesKey("search_on")

class SettingsStore(private val context: Context) {
    private val allowed =
        retentionChoices(context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0)

    val settings: Flow<Settings> = context.store.data.map(::read)

    /** Liked photos that have not been moved into their folder yet. */
    val likes: Flow<Set<Long>> = context.store.data.map { preferences ->
        preferences[likesKey].orEmpty().mapNotNullTo(HashSet()) { it.toLongOrNull() }
    }

    suspend fun updateLikes(change: (Set<Long>) -> Set<Long>) {
        context.store.edit { preferences ->
            val old = preferences[likesKey].orEmpty().mapNotNullTo(HashSet()) { it.toLongOrNull() }
            preferences[likesKey] = change(old).mapTo(HashSet()) { it.toString() }
        }
    }

    /** The folder each liked photo was moved out of. */
    val likedFrom: Flow<Map<Long, String>> = context.store.data.map { folders(it) }

    suspend fun updateLikedFrom(change: (Map<Long, String>) -> Map<Long, String>) {
        context.store.edit { preferences ->
            preferences[likedFromKey] = change(folders(preferences)).mapTo(HashSet()) { "${it.key}|${it.value}" }
        }
    }

    private fun folders(preferences: Preferences): Map<Long, String> =
        preferences[likedFromKey].orEmpty()
            .mapNotNull { line -> line.substringBefore('|').toLongOrNull()?.let { it to line.substringAfter('|') } }
            .toMap()

    /** Albums to look for faces in. Empty until you have chosen. */
    val faceAlbums: Flow<Set<Long>> = context.store.data.map { preferences ->
        preferences[faceAlbumsKey].orEmpty().mapNotNullTo(HashSet()) { it.toLongOrNull() }
    }

    suspend fun setFaceAlbums(albums: Set<Long>) {
        context.store.edit { it[faceAlbumsKey] = albums.mapTo(HashSet()) { id -> id.toString() } }
    }

    /** Whether photos are to be indexed for search. */
    val searchOn: Flow<Boolean> = context.store.data.map { it[searchKey] == true }

    suspend fun setSearchOn(on: Boolean) {
        context.store.edit { it[searchKey] = on }
    }

    suspend fun update(change: (Settings) -> Settings) {
        context.store.edit { preferences ->
            val new = change(read(preferences))
            preferences[themeKey] = new.theme.name
            preferences[accentKey] = new.accent.name
            preferences[retentionKey] = new.retentionDays
            preferences[sortKey] = new.sort.name
            preferences[columnsKey] = new.gridColumns
            preferences[faceSizeKey] = new.minFaceSize
            preferences[faceMatchKey] = new.faceMatch
            preferences[albumColumnsKey] = new.albumColumns
            preferences[personFacesKey] = new.personFaces
            preferences[personSortKey] = new.personSort.name
        }
    }

    private fun read(preferences: Preferences): Settings {
        val defaults = Settings()
        return Settings(
            theme = preferences[themeKey].toEnum(defaults.theme),
            accent = preferences[accentKey].toEnum(defaults.accent),
            retentionDays = preferences[retentionKey]?.takeIf { it in allowed } ?: defaults.retentionDays,
            sort = preferences[sortKey].toEnum(defaults.sort),
            gridColumns = preferences[columnsKey] ?: defaults.gridColumns,
            minFaceSize = preferences[faceSizeKey] ?: defaults.minFaceSize,
            faceMatch = faceMatchFrom(preferences[faceMatchKey], preferences[looserFaceMatchKey]),
            albumColumns = preferences[albumColumnsKey] ?: defaults.albumColumns,
            personFaces = preferences[personFacesKey] ?: defaults.personFaces,
            personSort = preferences[personSortKey].toEnum(defaults.personSort),
        )
    }

    private inline fun <reified T : Enum<T>> String?.toEnum(fallback: T): T =
        enumValues<T>().firstOrNull { it.name == this } ?: fallback
}
