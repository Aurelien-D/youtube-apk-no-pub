package com.ninatube.app

import android.util.Log
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ninatube.app.data.Category
import com.ninatube.app.data.PageToken
import com.ninatube.app.data.Quality
import com.ninatube.app.data.StreamSelector
import com.ninatube.app.data.VideoDetails
import com.ninatube.app.data.VideoItem
import com.ninatube.app.data.VideoPage
import com.ninatube.app.data.VideoRepository
import com.ninatube.app.data.YouTubeLinks
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class FeedState(
    val category: Category = Category.PODCASTS,
    /** Recherche affichée ; null quand on parcourt une catégorie. */
    val query: String? = null,
    val items: List<VideoItem> = emptyList(),
    val next: PageToken? = null,
    val loading: Boolean = false,
    val loadingMore: Boolean = false,
    @StringRes val error: Int? = null,
)

data class WatchState(
    val url: String,
    /** Affiché pendant le chargement, quand on vient d'une liste. */
    val preview: VideoItem? = null,
    val details: VideoDetails? = null,
    val quality: Quality? = null,
    /** Faux quand la vidéo est réduite dans le mini-lecteur. */
    val expanded: Boolean = true,
    @StringRes val error: Int? = null,
) {
    val title get() = details?.title ?: preview?.title.orEmpty()
}

/** Ordre de lecture à transmettre une seule fois au lecteur, identifié par [serial]. */
data class PlaybackRequest(val serial: Int, val details: VideoDetails, val quality: Quality)

class MainViewModel(
    private val repository: VideoRepository,
    /** Hauteur d'image maximale choisie par défaut, selon le réseau du moment. */
    private val defaultMaxHeight: () -> Int,
) : ViewModel() {

    private val _feed = MutableStateFlow(FeedState())
    val feed: StateFlow<FeedState> = _feed.asStateFlow()

    private val _watch = MutableStateFlow<WatchState?>(null)
    val watch: StateFlow<WatchState?> = _watch.asStateFlow()

    private val _playback = MutableStateFlow<PlaybackRequest?>(null)
    val playback: StateFlow<PlaybackRequest?> = _playback.asStateFlow()

    private val _suggestions = MutableStateFlow<List<String>>(emptyList())
    val suggestions: StateFlow<List<String>> = _suggestions.asStateFlow()

    private var feedJob: Job? = null
    private var watchJob: Job? = null
    private var suggestionJob: Job? = null
    private var consumedSerial = 0

    init {
        showCategory(Category.PODCASTS)
    }

    fun showCategory(category: Category) = loadFeed(FeedState(category = category)) {
        repository.category(category)
    }

    /** Lance une recherche, ou ouvre directement la vidéo si [text] contient son lien. */
    fun submit(text: String) {
        val query = text.trim()
        if (query.isEmpty()) return
        clearSuggestions()
        val link = YouTubeLinks.findVideo(query)
        if (link != null) return open(link)
        loadFeed(FeedState(category = _feed.value.category, query = query)) { repository.search(query) }
    }

    fun retryFeed() {
        val state = _feed.value
        if (state.query != null) submit(state.query) else showCategory(state.category)
    }

    fun loadMore() {
        val state = _feed.value
        val token = state.next ?: return
        if (state.loading || state.loadingMore) return
        _feed.update { it.copy(loadingMore = true) }
        feedJob = viewModelScope.launch {
            attempt({ repository.more(token) }, { page ->
                _feed.update {
                    // YouTube répète parfois une vidéo d'une page à l'autre.
                    it.copy(items = (it.items + page.items).distinctBy(VideoItem::url), next = page.next, loadingMore = false)
                }
            }, {
                _feed.update { it.copy(next = null, loadingMore = false) }
            })
        }
    }

    fun onQueryChanged(text: String) {
        suggestionJob?.cancel()
        if (text.isBlank() || YouTubeLinks.isYouTubeLink(text)) {
            _suggestions.value = emptyList()
            return
        }
        suggestionJob = viewModelScope.launch {
            delay(250)
            attempt({ repository.suggestions(text) }, { _suggestions.value = it }, { _suggestions.value = emptyList() })
        }
    }

    fun clearSuggestions() {
        suggestionJob?.cancel()
        _suggestions.value = emptyList()
    }

    fun open(item: VideoItem) = open(item.url, item)

    fun open(url: String, preview: VideoItem? = null) {
        val current = _watch.value
        if (current != null && current.url == url && current.error == null) return expand()
        load(WatchState(url, preview))
    }

    /** Redemande des adresses de flux neuves : celles de YouTube expirent après quelques heures. */
    fun retryWatch() {
        val state = _watch.value ?: return
        load(state.copy(details = null, error = null), preferredQuality = state.quality?.label)
    }

    fun selectQuality(quality: Quality) {
        val details = _watch.value?.details ?: return
        _watch.update { it?.copy(quality = quality) }
        play(details, quality)
    }

    fun onPlaybackError() = _watch.update { it?.copy(error = R.string.error_playback) }

    fun expand() = _watch.update { it?.copy(expanded = true) }

    fun collapse() = _watch.update { it?.copy(expanded = false) }

    fun close() {
        watchJob?.cancel()
        _watch.value = null
        _playback.value = null
    }

    /** Vrai une seule fois par demande, même si l'interface est recréée entre-temps. */
    fun consume(request: PlaybackRequest): Boolean {
        if (request.serial <= consumedSerial) return false
        consumedSerial = request.serial
        return true
    }

    private fun load(state: WatchState, preferredQuality: String? = null) {
        watchJob?.cancel()
        _watch.value = state
        watchJob = viewModelScope.launch {
            attempt({ repository.details(state.url) }, { details ->
                val quality = details.qualities.firstOrNull { it.label == preferredQuality }
                    ?: StreamSelector.default(details.qualities, defaultMaxHeight())
                _watch.update { it?.copy(details = details, quality = quality) }
                play(details, quality)
            }, { error ->
                _watch.update { it?.copy(error = errorMessage(error)) }
            })
        }
    }

    private fun play(details: VideoDetails, quality: Quality) {
        _playback.update { PlaybackRequest((it?.serial ?: consumedSerial) + 1, details, quality) }
    }

    private fun loadFeed(initial: FeedState, request: suspend () -> VideoPage) {
        feedJob?.cancel()
        _feed.value = initial.copy(loading = true)
        feedJob = viewModelScope.launch {
            attempt(request, { page ->
                _feed.value = initial.copy(items = page.items.distinctBy(VideoItem::url), next = page.next)
            }, { error ->
                _feed.value = initial.copy(error = errorMessage(error))
            })
        }
    }

    private suspend fun <T> attempt(block: suspend () -> T, onSuccess: (T) -> Unit, onError: (Throwable) -> Unit) {
        val result = try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("NinaTube", "Requête YouTube en échec", e)
            return onError(e)
        }
        onSuccess(result)
    }
}
