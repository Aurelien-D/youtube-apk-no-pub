package com.ninatube.app

import android.util.Log
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ninatube.app.data.Category
import com.ninatube.app.data.Library
import com.ninatube.app.data.PageToken
import com.ninatube.app.data.PersonalFeed
import com.ninatube.app.data.Quality
import com.ninatube.app.data.Segment
import com.ninatube.app.data.SegmentSource
import com.ninatube.app.data.Settings
import com.ninatube.app.data.StreamSelector
import com.ninatube.app.data.Subtitle
import com.ninatube.app.data.VideoDetails
import com.ninatube.app.data.VideoItem
import com.ninatube.app.data.VideoPage
import com.ninatube.app.data.VideoRepository
import com.ninatube.app.data.YouTubeLinks
import com.ninatube.app.playback.PlaybackSpec
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class FeedState(
    val category: Category = Category.FOR_YOU,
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
    val subtitle: Subtitle? = null,
    /** Faux quand la vidéo est réduite dans le mini-lecteur. */
    val expanded: Boolean = true,
    @StringRes val error: Int? = null,
) {
    val title get() = details?.title ?: preview?.title.orEmpty()
}

/** Ordre de lecture à transmettre une seule fois au lecteur, identifié par [serial]. */
data class PlaybackRequest(
    val serial: Int,
    val details: VideoDetails,
    val spec: PlaybackSpec,
    /** Où commencer si la vidéo n'est pas déjà en cours de lecture. */
    val startMs: Long,
)

class MainViewModel(
    private val repository: VideoRepository,
    private val library: Library,
    private val personalFeed: PersonalFeed,
    private val settings: Settings,
    private val segmentSource: SegmentSource,
    /** Hauteur d'image maximale choisie par défaut, selon le réseau du moment. */
    private val defaultMaxHeight: () -> Int,
) : ViewModel() {

    private val _feed = MutableStateFlow(FeedState(loading = true))
    val feed: StateFlow<FeedState> = _feed.asStateFlow()

    private val _watch = MutableStateFlow<WatchState?>(null)
    val watch: StateFlow<WatchState?> = _watch.asStateFlow()

    private val _playback = MutableStateFlow<PlaybackRequest?>(null)
    val playback: StateFlow<PlaybackRequest?> = _playback.asStateFlow()

    private val _suggestions = MutableStateFlow<List<String>>(emptyList())
    val suggestions: StateFlow<List<String>> = _suggestions.asStateFlow()

    private val _messages = MutableSharedFlow<Int>(extraBufferCapacity = 4)
    /** Textes brefs à afficher une fois. */
    val messages: SharedFlow<Int> = _messages.asSharedFlow()

    private var segments = emptyList<Segment>()
    private var subtitlePath: String? = null
    private var startMs = 0L

    private var feedJob: Job? = null
    private var watchJob: Job? = null
    private var suggestionJob: Job? = null
    private var subtitleJob: Job? = null
    private var consumedSerial = 0

    init {
        // Rien à personnaliser au premier lancement : on montre une catégorie bien remplie.
        feedJob = viewModelScope.launch {
            showCategory(if (personalFeed.isAvailable()) Category.FOR_YOU else Category.PODCASTS)
        }
    }

    fun showCategory(category: Category) = loadFeed(FeedState(category = category)) {
        if (category == Category.FOR_YOU) VideoPage(personalFeed.forYou(), next = null) else repository.category(category)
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
        _watch.update { it?.copy(quality = quality) }
        play()
    }

    /** Null désactive les sous-titres. Le choix vaut aussi pour les vidéos suivantes. */
    fun selectSubtitle(subtitle: Subtitle?) {
        settings.setSubtitleLanguage(subtitle?.language)
        subtitleJob?.cancel()
        subtitleJob = viewModelScope.launch {
            loadSubtitle(subtitle)
            play()
        }
    }

    fun onPlaybackError() = _watch.update { it?.copy(error = R.string.error_playback) }

    fun expand() = _watch.update { it?.copy(expanded = true) }

    fun collapse() = _watch.update { it?.copy(expanded = false) }

    fun close() {
        watchJob?.cancel()
        subtitleJob?.cancel()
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
        subtitleJob?.cancel()
        _watch.value = state
        watchJob = viewModelScope.launch {
            val skippable = async { segmentSource.segments(state.url, settings.state.value.skip) }
            attempt({ repository.details(state.url) }, { details -> prepare(details, preferredQuality, skippable) }, { error ->
                skippable.cancel()
                _watch.update { it?.copy(error = errorMessage(error)) }
            })
        }
    }

    private suspend fun prepare(details: VideoDetails, preferredQuality: String?, skippable: Deferred<List<Segment>>) {
        val quality = details.qualities.firstOrNull { it.label == preferredQuality }
            ?: StreamSelector.default(details.qualities, defaultMaxHeight())
        startMs = if (details.isLive) 0 else library.resumePosition(details.url)
        if (settings.state.value.keepHistory) library.recordWatch(details.toItem())
        segments = skippable.await()
        val language = settings.state.value.subtitleLanguage
        loadSubtitle(details.subtitles.firstOrNull { language != null && it.language == language })
        _watch.update { it?.copy(details = details, quality = quality) }
        play()
    }

    /** Un échec est signalé mais n'empêche pas de regarder la vidéo. */
    private suspend fun loadSubtitle(subtitle: Subtitle?) {
        subtitlePath = null
        _watch.update { it?.copy(subtitle = null) }
        if (subtitle == null) return
        attempt({ repository.subtitleFile(subtitle) }, { file ->
            subtitlePath = file.path
            _watch.update { it?.copy(subtitle = subtitle) }
        }, { _messages.tryEmit(R.string.error_subtitles) })
    }

    private fun play() {
        val state = _watch.value ?: return
        val details = state.details ?: return
        val quality = state.quality ?: return
        val spec = PlaybackSpec(quality.source, subtitlePath, segments)
        _playback.update { PlaybackRequest((it?.serial ?: consumedSerial) + 1, details, spec, startMs) }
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

}

/** Exécute une requête et signale son échec, sans masquer l'annulation de la coroutine. */
internal suspend fun <T> attempt(
    block: suspend () -> T,
    onSuccess: suspend (T) -> Unit,
    onError: suspend (Throwable) -> Unit,
) {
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
