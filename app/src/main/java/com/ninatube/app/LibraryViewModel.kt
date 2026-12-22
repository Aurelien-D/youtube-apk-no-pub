package com.ninatube.app

import android.util.Log
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ninatube.app.data.ChannelRef
import com.ninatube.app.data.Library
import com.ninatube.app.data.PageToken
import com.ninatube.app.data.PersonalFeed
import com.ninatube.app.data.Takeout
import com.ninatube.app.data.VideoItem
import com.ninatube.app.data.VideoRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import java.io.IOException
import java.io.InputStream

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

sealed interface ImportState {
    data object Idle : ImportState
    data object Running : ImportState
    data class Done(val videos: Int, val channels: Int) : ImportState
    data object Failed : ImportState
}

/** Nouvelles vidéos des chaînes suivies, et page d'une chaîne. */
class LibraryViewModel(
    private val repository: VideoRepository,
    private val library: Library,
    private val personalFeed: PersonalFeed,
) : ViewModel() {

    private val _feed = MutableStateFlow(SubscriptionFeedState())
    val feed: StateFlow<SubscriptionFeedState> = _feed.asStateFlow()

    private val _channel = MutableStateFlow<ChannelState?>(null)
    val channel: StateFlow<ChannelState?> = _channel.asStateFlow()

    private val _import = MutableStateFlow<ImportState>(ImportState.Idle)
    val import: StateFlow<ImportState> = _import.asStateFlow()

    private var feedJob: Job? = null
    private var channelJob: Job? = null

    /** Sans [force], ne redemande que ce qui date. */
    fun refresh(force: Boolean) {
        val channels = library.subscriptions.value ?: return
        val outdated = personalFeed.outdated(channels, force)
        feedJob?.cancel()
        _feed.value = SubscriptionFeedState(personalFeed.known(channels), loading = outdated.isNotEmpty())
        if (outdated.isEmpty()) return
        feedJob = viewModelScope.launch {
            val error = personalFeed.refresh(outdated)
            val items = personalFeed.known(channels)
            _feed.value = SubscriptionFeedState(items, error = error?.takeIf { items.isEmpty() }?.let(::errorMessage))
        }
    }

    /** Importe un export Google Takeout, puis appelle [onImported] si quelque chose a été trouvé. */
    fun import(open: () -> InputStream?, onImported: () -> Unit) {
        if (_import.value == ImportState.Running) return
        _import.value = ImportState.Running
        viewModelScope.launch {
            _import.value = try {
                val data = runInterruptible(Dispatchers.IO) { open()?.use(Takeout::read) }
                if (data == null || (data.history.isEmpty() && data.subscriptions.isEmpty())) {
                    ImportState.Failed
                } else {
                    library.import(data)
                    onImported()
                    ImportState.Done(data.history.distinctBy { it.video.url }.size, data.subscriptions.size)
                }
            } catch (e: IOException) {
                Log.w("NinaTube", "Import en échec", e)
                ImportState.Failed
            } catch (e: SecurityException) {
                Log.w("NinaTube", "Fichier non accessible", e)
                ImportState.Failed
            }
        }
    }

    fun dismissImport() {
        if (_import.value != ImportState.Running) _import.value = ImportState.Idle
    }

    fun openChannel(ref: ChannelRef) {
        channelJob?.cancel()
        _channel.value = ChannelState(ref)
        channelJob = viewModelScope.launch {
            attempt({ repository.channel(ref.url) }, { channel ->
                // L'adresse d'origine reste la clé de l'abonnement.
                val current = channel.ref.copy(url = ref.url)
                library.updateChannel(current)
                _channel.value = ChannelState(
                    ref = current,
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
}
