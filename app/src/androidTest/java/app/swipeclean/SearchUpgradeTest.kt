package app.swipeclean

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import androidx.test.platform.app.InstrumentationRegistry
import app.swipeclean.core.data.AppDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

/** Adding the search tables must not lose names, tags or the bin. */
class SearchUpgradeTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun namesTagsAndTheBinSurviveTheUpgrade() {
        context.deleteDatabase("swipeclean.db")
        val file = context.getDatabasePath("swipeclean.db").apply { parentFile!!.mkdirs() }
        val assets = InstrumentationRegistry.getInstrumentation().context.assets
        val schema = JSONObject(
            assets.open("app.swipeclean.core.data.AppDatabase/4.json").bufferedReader().use { it.readText() },
        ).getJSONObject("database")
        BundledSQLiteDriver().open(file.absolutePath).use { old ->
            val tables = schema.getJSONArray("entities")
            for (i in 0 until tables.length()) {
                val table = tables.getJSONObject(i)
                val name = table.getString("tableName")
                old.execSQL(table.getString("createSql").replace("\${TABLE_NAME}", name))
                val indices = table.optJSONArray("indices") ?: continue
                for (j in 0 until indices.length()) {
                    old.execSQL(indices.getJSONObject(j).getString("createSql").replace("\${TABLE_NAME}", name))
                }
            }
            val setup = schema.getJSONArray("setupQueries")
            for (i in 0 until setup.length()) old.execSQL(setup.getString(i))
            old.execSQL("INSERT INTO bin (mediaId, sizeBytes, takenAt, stagedAt) VALUES (7, 1, 2, 3)")
            old.execSQL("INSERT INTO person (id, name, hidden) VALUES (1, 'Ada', 0)")
            old.execSQL("INSERT INTO tag (mediaId, personId) VALUES (7, 1)")
            old.execSQL("PRAGMA user_version = 4")
        }

        val database = AppDatabase.open(context)
        try {
            runBlocking {
                assertEquals(listOf(7L), database.bin().all().map { it.mediaId })
                assertEquals(listOf("Ada"), database.faces().observePeople().first().map { it.name })
                assertEquals(listOf(7L), database.faces().tags().map { it.mediaId })
                // Old tags are still to be searched, and nobody starts as a favourite.
                assertEquals(listOf(false), database.faces().tags().map { it.looked })
                assertEquals(listOf(false), database.faces().people().map { it.favourite })
                assertEquals(0, database.search().lookedCount().first())
            }
        } finally {
            database.close()
            context.deleteDatabase("swipeclean.db")
        }
    }
}
