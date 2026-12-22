package com.ninatube.app.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.ninatube.app.ChannelState
import com.ninatube.app.R
import com.ninatube.app.SubscriptionFeedState
import com.ninatube.app.data.ChannelRef
import com.ninatube.app.data.Release
import com.ninatube.app.data.SegmentCategory
import com.ninatube.app.data.SettingsState
import com.ninatube.app.data.UpdateState
import com.ninatube.app.data.VideoItem
import androidx.compose.material3.Tab as MaterialTab

enum class Tab(@StringRes val label: Int, val icon: Int) {
    HOME(R.string.tab_home, R.drawable.ic_home),
    SUBSCRIPTIONS(R.string.tab_subscriptions, R.drawable.ic_subscriptions),
    LIBRARY(R.string.tab_library, R.drawable.ic_library),
}

@Composable
fun BottomBar(selected: Tab, onSelect: (Tab) -> Unit) {
    // Les marges du système sont déjà appliquées par l'écran.
    NavigationBar(windowInsets = WindowInsets(0)) {
        Tab.entries.forEach {
            NavigationBarItem(
                selected = it == selected,
                onClick = { onSelect(it) },
                icon = { Icon(painterResource(it.icon), contentDescription = null) },
                label = { Text(stringResource(it.label)) },
            )
        }
    }
}

/** Remplace [BottomBar] sur tablette, où la place est sur les côtés. */
@Composable
fun SideBar(selected: Tab, onSelect: (Tab) -> Unit) {
    NavigationRail(Modifier.width(96.dp), windowInsets = WindowInsets(0)) {
        Spacer(Modifier.weight(1f))
        Tab.entries.forEach {
            NavigationRailItem(
                selected = it == selected,
                onClick = { onSelect(it) },
                icon = { Icon(painterResource(it.icon), contentDescription = null) },
                label = { Text(stringResource(it.label)) },
                modifier = Modifier.padding(vertical = 8.dp),
            )
        }
        Spacer(Modifier.weight(1f))
    }
}

/** L'image de la chaîne, ou son initiale quand elle n'est pas connue. */
@Composable
private fun Avatar(channel: ChannelRef, modifier: Modifier) {
    Box(modifier.clip(CircleShape).background(MaterialTheme.colorScheme.secondaryContainer), Alignment.Center) {
        if (channel.avatarUrl == null) {
            Text(
                channel.name.take(1).uppercase(),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
        } else {
            AsyncImage(channel.avatarUrl, contentDescription = null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
    }
}

@Composable
fun ChannelHeader(
    channel: ChannelRef,
    subscribed: Boolean,
    onSubscribe: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    detail: String? = null,
) {
    Row(modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Avatar(channel, Modifier.size(40.dp))
        Column(Modifier.weight(1f)) {
            Text(
                channel.name,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (detail != null) {
                Text(
                    detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (subscribed) FilledTonalButton({ onSubscribe(false) }) { Text(stringResource(R.string.subscribed)) }
        else Button({ onSubscribe(true) }) { Text(stringResource(R.string.subscribe)) }
    }
}

@Composable
fun ChannelScreen(
    state: ChannelState,
    subscribed: Boolean,
    onSubscribe: (Boolean) -> Unit,
    onBack: () -> Unit,
    onOpen: (VideoItem) -> Unit,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(end = 16.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onBack) { Icon(painterResource(R.drawable.ic_back), stringResource(R.string.back)) }
            ChannelHeader(
                state.ref,
                subscribed,
                onSubscribe,
                detail = state.subscriberCount.takeIf { it > 0 }?.let(::formatSubscribers),
            )
        }
        when {
            state.loading -> Loading()
            state.error != null -> Message(stringResource(state.error), onRetry)
            state.items.isEmpty() -> Message(stringResource(R.string.no_results), onRetry)
            else -> VideoFeed(state.items, onOpen, loadingMore = state.loadingMore, onLoadMore = onLoadMore)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubscriptionsScreen(
    channels: List<ChannelRef>?,
    feed: SubscriptionFeedState,
    onRefresh: () -> Unit,
    onChannel: (ChannelRef) -> Unit,
    onOpen: (VideoItem) -> Unit,
) {
    when {
        channels == null -> Loading()
        channels.isEmpty() -> Message(stringResource(R.string.empty_subscriptions), onRetry = null)
        else -> PullToRefreshBox(feed.loading, onRefresh, Modifier.fillMaxSize()) {
            VideoFeed(feed.items, onOpen) {
                Column {
                    LazyRow(Modifier.padding(vertical = 8.dp)) {
                        items(channels, key = ChannelRef::url) { channel ->
                            Column(
                                Modifier.width(84.dp).clickable { onChannel(channel) }.padding(6.dp),
                                Arrangement.spacedBy(4.dp),
                                Alignment.CenterHorizontally,
                            ) {
                                Avatar(channel, Modifier.size(56.dp))
                                Text(
                                    channel.name,
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                    if (feed.error != null) Message(stringResource(feed.error), onRefresh)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    favorites: List<VideoItem>,
    history: List<VideoItem>,
    onOpen: (VideoItem) -> Unit,
    onClearHistory: () -> Unit,
    onImport: () -> Unit,
    settings: @Composable () -> Unit,
) {
    var page by rememberSaveable { mutableStateOf(0) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var confirmClear by rememberSaveable { mutableStateOf(false) }
    var filter by rememberSaveable { mutableStateOf("") }

    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            PrimaryTabRow(page, Modifier.weight(1f)) {
                listOf(R.string.favorites, R.string.history).forEachIndexed { index, title ->
                    MaterialTab(page == index, onClick = { page = index }, text = { Text(stringResource(title)) })
                }
            }
            IconButton({ showSettings = true }) {
                Icon(painterResource(R.drawable.ic_settings), stringResource(R.string.settings))
            }
        }
        val all = if (page == 0) favorites else history
        if (all.isEmpty()) {
            Message(stringResource(if (page == 0) R.string.empty_favorites else R.string.empty_history), onRetry = null)
            if (page == 1) {
                Button(onImport, Modifier.align(Alignment.CenterHorizontally)) { Text(stringResource(R.string.import_title)) }
            }
            return@Column
        }
        Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                filter,
                onValueChange = { filter = it },
                Modifier.weight(1f),
                placeholder = { Text(stringResource(R.string.search), maxLines = 1) },
                leadingIcon = { Icon(painterResource(R.drawable.ic_search), contentDescription = null) },
                singleLine = true,
                shape = CircleShape,
            )
            if (page == 1) TextButton({ confirmClear = true }) { Text(stringResource(R.string.clear)) }
        }
        val videos = remember(all, filter) {
            val words = filter.trim().split(' ')
            all.filter { video -> words.all { video.title.contains(it, true) || video.channel.contains(it, true) } }
        }
        if (videos.isEmpty()) Message(stringResource(R.string.no_results), onRetry = null)
        LazyVerticalGrid(GridCells.Adaptive(360.dp), Modifier.fillMaxSize()) {
            items(videos, key = VideoItem::url) { VideoRow(it, onClick = { onOpen(it) }) }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            text = { Text(stringResource(R.string.clear_history_confirm)) },
            confirmButton = {
                TextButton({
                    confirmClear = false
                    onClearHistory()
                }) { Text(stringResource(R.string.clear)) }
            },
            dismissButton = { TextButton({ confirmClear = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    if (showSettings) {
        ModalBottomSheet(onDismissRequest = { showSettings = false }) {
            settings()
        }
    }
}

private fun SegmentCategory.label() = when (this) {
    SegmentCategory.SPONSOR -> R.string.skip_sponsor
    SegmentCategory.SELF_PROMOTION -> R.string.skip_self_promotion
    SegmentCategory.REMINDER -> R.string.skip_reminder
    SegmentCategory.INTRO -> R.string.skip_intro
    SegmentCategory.OUTRO -> R.string.skip_outro
}

@Composable
fun SettingsContent(
    settings: SettingsState,
    onSkip: (SegmentCategory, Boolean) -> Unit,
    onKeepHistory: (Boolean) -> Unit,
    onHideShorts: (Boolean) -> Unit,
    onImport: () -> Unit,
    version: String,
    update: UpdateState,
    onCheckUpdate: () -> Unit,
    onUpdate: (Release) -> Unit,
) {
    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 16.dp)) {
        Text(stringResource(R.string.version, version), style = MaterialTheme.typography.titleMedium)
        UpdateStatus(update, onCheckUpdate, onUpdate)
        FilledTonalButton(onImport, Modifier.padding(vertical = 8.dp)) { Text(stringResource(R.string.import_title)) }
        Option(stringResource(R.string.hide_shorts), null, settings.hideShorts, onHideShorts)
        Text(stringResource(R.string.skip_title), Modifier.padding(top = 16.dp), style = MaterialTheme.typography.titleMedium)
        SegmentCategory.entries.forEach {
            Option(stringResource(it.label()), null, it in settings.skip) { on -> onSkip(it, on) }
        }
        Text(
            stringResource(R.string.skip_credit),
            Modifier.padding(bottom = 16.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Option(
            stringResource(R.string.keep_history),
            stringResource(R.string.keep_history_detail),
            settings.keepHistory,
            onKeepHistory,
        )
    }
}

@Composable
private fun Option(title: String, detail: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(vertical = 4.dp),
        Arrangement.spacedBy(16.dp),
        Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title)
            if (detail != null) {
                Text(
                    detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Switch(checked, onChange)
    }
}
