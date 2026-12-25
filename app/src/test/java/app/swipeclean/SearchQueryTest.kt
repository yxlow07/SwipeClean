package app.swipeclean

import app.swipeclean.core.media.MediaItem
import app.swipeclean.core.search.Filter
import app.swipeclean.core.search.SearchData
import app.swipeclean.core.search.Seen
import app.swipeclean.core.search.Tokenizer
import app.swipeclean.core.search.narrow
import app.swipeclean.core.search.packed
import app.swipeclean.core.search.rank
import app.swipeclean.core.search.readQuery
import java.io.File
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.system.measureTimeMillis
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchQueryTest {
    private val today = LocalDate.of(2026, 12, 25)
    private val albums = mapOf(1L to "Camera", 2L to "Food", 3L to "Trip 2024")

    private fun read(text: String, ignored: Set<String> = emptySet()) = readQuery(text, today, albums, ignored)

    private fun photo(id: Long, date: LocalDate, album: Long = 1) =
        MediaItem(id, album, "A", 1, date.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli(), 1)

    @Test
    fun datesAndAlbumsBecomeFiltersAndTheRestStaysAsWords() {
        val query = read("dog on the beach in December 2025")
        assertEquals("dog on the beach", query.words)
        assertEquals(listOf("December 2025"), query.filters.map { it.label })

        val album = read("cake in food last year")
        assertEquals("cake", album.words)
        assertEquals(setOf("food", "last year"), album.filters.map { it.label.lowercase() }.toSet())

        assertEquals("", read("Trip 2024").words)
        assertEquals(listOf("Trip 2024"), read("Trip 2024").filters.map { it.label })
        // Not a date or a whole word.
        assertEquals("maybe 20250101 seafood", read("maybe 20250101 seafood").words)
    }

    @Test
    fun aFilterTurnedBackIntoWordsIsSearchedFor() {
        val query = read("march of the penguins", ignored = setOf("march"))
        assertEquals("march of the penguins", query.words)
        assertTrue(query.filters.isEmpty())
    }

    @Test
    fun datesPickTheRightDays() {
        val photos = listOf(
            photo(1, LocalDate.of(2026, 12, 25)),
            photo(2, LocalDate.of(2026, 12, 15)),
            photo(3, LocalDate.of(2025, 12, 1)),
            photo(4, LocalDate.of(2025, 3, 1)),
        )
        fun found(text: String) = narrow(photos, read(text).filters, null, ZoneOffset.UTC).map { it.id }
        assertEquals(listOf(1L), found("today"))
        assertEquals(listOf(2L), found("last week"))
        assertEquals(listOf(1L, 2L, 3L), found("december"))
        assertEquals(listOf(3L, 4L), found("2025"))
        assertEquals(listOf(4L), found("March 2025"))
    }

    @Test
    fun peopleNarrowToAnyOfThem() {
        val photos = (1L..3L).map { photo(it, today) }
        assertEquals(listOf(1L, 3L), narrow(photos, emptyList<Filter>(), setOf(1L, 3L), ZoneOffset.UTC).map { it.id })
    }

    private fun seen(x: Float, y: Float) = Seen(floatArrayOf(x, y).packed())

    @Test
    fun textMatchesComeFirstThenTheClosestPictures() {
        val photos = (1L..5L).map { photo(it, today.minusDays(it)) }
        val data = SearchData(
            looks = mapOf(1L to seen(0.2f, 0.98f), 2L to seen(0.25f, 0.97f), 3L to seen(0.05f, 1f), 4L to seen(1f, 0f)),
            texts = mapOf(4L to "boarding pass", 5L to "compass"),
        )
        val found = rank(photos, "Pass", floatArrayOf(1f, 0f), data).map { it.id }
        // 3 is too far below the best picture, and "compass" does not start with "pass".
        assertEquals(listOf(4L, 2L, 1L), found)
        assertEquals(listOf(1L, 2L, 3L, 4L, 5L), rank(photos, "", null, data).map { it.id })
    }

    @Test
    fun rankingALargeLibraryIsQuick() {
        val random = java.util.Random(1)
        val bytes = { ByteArray(512).also(random::nextBytes) }
        val photos = (1L..30_000L).map { photo(it, today) }
        val data = SearchData(looks = photos.associate { it.id to Seen(bytes()) })
        val words = FloatArray(512) { random.nextFloat() / 16 }
        rank(photos, "dog", words, data)
        val millis = measureTimeMillis { rank(photos, "dog", words, data) }
        println("ranked 30000 in $millis ms")
        assertTrue("$millis ms", millis < 1000)
    }

    /** The numbers are what the Python tokenizer this model was made with gives. */
    @Test
    fun wordsBecomeTheSameNumbersAsInTheReference() {
        val tokenizer = Tokenizer(File("src/main/assets/search_merges.txt").readLines())
        fun check(text: String, vararg pieces: Int) {
            val expected = LongArray(77)
            intArrayOf(49406, *pieces, 49407).forEachIndexed { i, id -> expected[i] = id.toLong() }
            assertArrayEquals(text, expected, tokenizer.encode(text))
        }
        check("dog on the beach", 1929, 525, 518, 2117)
        check("Boarding PASS  gate 42", 10086, 3511, 3302, 275, 273)
        check("mom's birthday, we're here!", 2543, 568, 1166, 267, 649, 982, 763, 256)
        check("café au lait — 2025", 15304, 2566, 572, 585, 2005, 273, 271, 273, 276)
        check("a 🐶 puppy", 320, 10631, 6829)
        check("supercalifragilisticexpialidocious", 1642, 2857, 13093, 2076, 5868, 26850, 835, 639, 38466)
        check("receipt \$12.50", 30479, 259, 272, 273, 269, 276, 271)
        check("  ")
    }
}
