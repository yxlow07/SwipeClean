package app.swipeclean.feature.search

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.swipeclean.SwipeCleanApp
import app.swipeclean.core.search.IndexProgress
import app.swipeclean.core.search.SearchIndexWorker
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class IndexState(
    /** You asked for photos to be indexed and have not paused it. */
    val on: Boolean = false,
    val progress: IndexProgress? = null,
    val looked: Int = 0,
    val read: Int = 0,
)

class IndexViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as SwipeCleanApp

    val state = combine(
        app.settings.searchOn,
        SearchIndexWorker.state(application),
        app.database.search().lookedCount(),
        app.database.search().readCount(),
        ::IndexState,
    ).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), IndexState())

    init {
        // New photos are picked up when the app opens.
        resume()
    }

    fun resume() {
        viewModelScope.launch { if (app.settings.searchOn.first()) SearchIndexWorker.start(app) }
    }

    fun start() {
        viewModelScope.launch {
            app.settings.setSearchOn(true)
            SearchIndexWorker.start(app)
        }
    }

    fun pause() {
        viewModelScope.launch {
            app.settings.setSearchOn(false)
            SearchIndexWorker.stop(app)
        }
    }
}
