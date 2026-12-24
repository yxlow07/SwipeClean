package app.swipeclean.core.data

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import app.swipeclean.core.media.SortOrder
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

enum class ThemeMode(val label: String) {
    System("System"), Light("Light"), Dark("Dark"), Black("Black"), Wallpaper("Wallpaper")
}

enum class Accent(val label: String) {
    Cobalt("Cobalt"), Teal("Teal"), Plum("Plum"), Amber("Amber")
}

val retentionChoices = listOf(3, 7, 14, 28)

data class Settings(
    val theme: ThemeMode = ThemeMode.System,
    val accent: Accent = Accent.Cobalt,
    val retentionDays: Int = 14,
    val sort: SortOrder = SortOrder.Newest,
)

private val Context.store by preferencesDataStore("settings")

private val themeKey = stringPreferencesKey("theme")
private val accentKey = stringPreferencesKey("accent")
private val retentionKey = intPreferencesKey("retention_days")
private val sortKey = stringPreferencesKey("sort")

class SettingsStore(private val context: Context) {
    val settings: Flow<Settings> = context.store.data.map(::read)

    suspend fun update(change: (Settings) -> Settings) {
        context.store.edit { preferences ->
            val new = change(read(preferences))
            preferences[themeKey] = new.theme.name
            preferences[accentKey] = new.accent.name
            preferences[retentionKey] = new.retentionDays
            preferences[sortKey] = new.sort.name
        }
    }

    private fun read(preferences: Preferences): Settings {
        val defaults = Settings()
        return Settings(
            theme = preferences[themeKey].toEnum(defaults.theme),
            accent = preferences[accentKey].toEnum(defaults.accent),
            retentionDays = preferences[retentionKey] ?: defaults.retentionDays,
            sort = preferences[sortKey].toEnum(defaults.sort),
        )
    }

    private inline fun <reified T : Enum<T>> String?.toEnum(fallback: T): T =
        enumValues<T>().firstOrNull { it.name == this } ?: fallback
}
