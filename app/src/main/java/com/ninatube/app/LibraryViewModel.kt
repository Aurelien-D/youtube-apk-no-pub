package com.ninatube.app

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ninatube.app.data.ChannelRef
import com.ninatube.app.data.Library
import com.ninatube.app.data.PageToken
import com.ninatube.app.data.VideoItem
import com.ninatube.app.data.VideoRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

data class SubscriptionFeedState(
    val items: List<VideoItem> = emptyList(),
    val loading: Boolean = false,
    @StringRes val error: Int? = null,
)

data class ChannelState(
    val ref: ChannelRef,
    val subscriberCount: Long = -1,
    val items: List<VideoItem> = emptyList(),
    val next: PageToken? = null,
    val loading: Boolean = true,
    val loadingMore: Boolean = false,
    @StringRes val error: Int? = null,
)

/** Nouvelles vidéos des chaînes suivies, et page d'une chaîne. */
class LibraryViewModel(
    private val repository: VideoRepository,
    private val library: Library,
    private val now: () -> Long = System::currentTimeMillis,
) : ViewModel() {

    private class Latest(val items: List<VideoItem>, val fetchedAt: Long)

    private val _feed = MutableStateFlow(SubscriptionFeedState())
    val feed: StateFlow<SubscriptionFeedState> = _feed.asStateFlow()

    private val _channel = MutableStateFlow<ChannelState?>(null)
    val channel: StateFlow<ChannelState?> = _channel.asStateFlow()

    private val latest = mutableMapOf<String, Latest>()
    private var feedJob: Job? = null
    private var channelJob: Job? = null

    /** Sans [force], ne redemande que les chaînes nouvelles ou vues il y a plus d'un quart d'heure. */
    fun refresh(force: Boolean) {
        val channels = library.subscriptions.value ?: return
        val outdated = channels.filter {
            val known = latest[it.url]
            force || known == null || now() - known.fetchedAt > MAX_AGE_MS
        }
        feedJob?.cancel()
        _feed.value = SubscriptionFeedState(merge(channels), loading = outdated.isNotEmpty())
        if (outdated.isEmpty()) return
        feedJob = viewModelScope.launch {
            val simultaneous = Semaphore(6)
            var error: Int? = null
            outdated.map { channel ->
                async {
                    simultaneous.withPermit {
                        attempt(
                            { repository.latest(channel) },
                            { latest[channel.url] = Latest(it, now()) },
                            { error = errorMessage(it) },
                        )
                    }
                }
            }.awaitAll()
            // Une chaîne en échec ne masque pas les autres.
            val items = merge(channels)
            _feed.value = SubscriptionFeedState(items, error = error.takeIf { items.isEmpty() })
        }
    }

    private fun merge(channels: List<ChannelRef>): List<VideoItem> =
        channels.flatMap { latest[it.url]?.items.orEmpty() }
            .distinctBy { it.url }
            .sortedByDescending { it.publishedAt ?: 0 }

    fun openChannel(ref: ChannelRef) {
        channelJob?.cancel()
        _channel.value = ChannelState(ref)
        channelJob = viewModelScope.launch {
            attempt({ repository.channel(ref.url) }, { channel ->
                _channel.value = ChannelState(
                    // L'adresse d'origine reste la clé de l'abonnement.
                    ref = channel.ref.copy(url = ref.url),
                    subscriberCount = channel.subscriberCount,
                    items = channel.videos.items.distinctBy { it.url },
                    next = channel.videos.next,
                    loading = false,
                )
            }, { error ->
                _channel.update { it?.copy(loading = false, error = errorMessage(error)) }
            })
        }
    }

    fun loadMoreOfChannel() {
        val state = _channel.value ?: return
        val token = state.next ?: return
        if (state.loading || state.loadingMore) return
        _channel.value = state.copy(loadingMore = true)
        channelJob = viewModelScope.launch {
            attempt({ repository.more(token) }, { page ->
                _channel.update {
                    it?.copy(items = (it.items + page.items).distinctBy(VideoItem::url), next = page.next, loadingMore = false)
                }
            }, {
                _channel.update { it?.copy(next = null, loadingMore = false) }
            })
        }
    }

    fun closeChannel() {
        channelJob?.cancel()
        _channel.value = null
    }

    private companion object {
        const val MAX_AGE_MS = 15 * 60 * 1000
    }
}
