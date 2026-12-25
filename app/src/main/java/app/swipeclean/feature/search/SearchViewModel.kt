package app.swipeclean.feature.search

import android.app.Application
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.swipeclean.SwipeCleanApp
import app.swipeclean.core.media.MediaItem
import app.swipeclean.core.search.Query
import app.swipeclean.core.search.SearchData
import app.swipeclean.core.search.Seen
import app.swipeclean.core.search.TextModel
import app.swipeclean.core.search.narrow
import app.swipeclean.core.search.rank
import app.swipeclean.core.search.readQuery
import app.swipeclean.feature.people.PersonInfo
import java.time.LocalDate
import java.time.ZoneId
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Typing pauses this long before a search. */
private const val PAUSE_MILLIS = 250L

/** [asked] tells one search from another. */
data class Results(
    val asked: String = "",
    val query: Query = Query(emptyList(), ""),
    val photos: List<MediaItem> = emptyList(),
)

private data class Ask(val text: String, val people: Set<Long>, val ignored: Set<String>)

private class Inputs(val ask: Ask, val items: List<MediaItem>, val people: List<PersonInfo>, val data: SearchData)

@OptIn(FlowPreview::class, kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class SearchViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as SwipeCleanApp

    var field by mutableStateOf(TextFieldValue())
    /** IDs of the people chosen; photos with any of them are searched. */
    var chosen by mutableStateOf(emptySet<Long>())
    /** Words you took back from being read as a date or album, in small letters. */
    var ignored by mutableStateOf(emptySet<String>())

    private val items = MutableStateFlow<List<MediaItem>>(emptyList())
    private val people = MutableStateFlow<List<PersonInfo>>(emptyList())
    private val data = MutableStateFlow(SearchData())

    private val modelLock = Mutex()
    private var model: TextModel? = null

    val results = combine(
        snapshotFlow { Ask(field.text.trim(), chosen, ignored) }.debounce(PAUSE_MILLIS),
        items,
        people,
        data,
        ::Inputs,
    )
        .mapLatest(::search)
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), Results())

    fun show(library: List<MediaItem>) {
        items.value = library
    }

    fun showPeople(found: List<PersonInfo>?) {
        people.value = found.orEmpty()
    }

    fun clear() {
        field = TextFieldValue()
        chosen = emptySet()
        ignored = emptySet()
    }

    /** Reads what has been indexed so far. */
    fun load() {
        viewModelScope.launch {
            data.value = withContext(Dispatchers.Default) {
                val dao = app.database.search()
                SearchData(
                    looks = dao.looks().filter { it.embedding.isNotEmpty() }.associate { it.mediaId to Seen(it.embedding) },
                    texts = dao.texts().associate { it.mediaId to it.text.lowercase() },
                )
            }
        }
    }

    private suspend fun search(inputs: Inputs): Results = with(inputs) {
        val albums = items.associate { it.bucketId to it.bucketName }
        val query = readQuery(ask.text, LocalDate.now(), albums, ask.ignored)
        val among = people.filter { it.id in ask.people }
        // Nothing asked: nothing shown, rather than the whole library.
        if (query.words.isEmpty() && query.filters.isEmpty() && among.isEmpty()) return@with Results(query = query)
        val photos = narrow(
            items,
            query.filters,
            if (among.isEmpty()) null else among.flatMapTo(HashSet()) { person -> person.photos.map { it.id } },
            ZoneId.systemDefault(),
        )
        val embedding = if (query.words.isEmpty() || data.looks.isEmpty()) null else embed(query.words)
        val asked = "${ask.text}|${ask.people.sorted()}|${ask.ignored.sorted()}"
        Results(asked, query, rank(photos, query.words, embedding, data))
    }

    /** Null if the model cannot run, which leaves text, people and dates working. */
    private suspend fun embed(words: String): FloatArray? = modelLock.withLock {
        try {
            (model ?: TextModel(app).also { model = it }).embed(words)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("SwipeClean", "Picture search failed", e)
            null
        }
    }

    override fun onCleared() {
        model?.close()
    }
}
