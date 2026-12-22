package com.ninatube.app.ui

import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.fromHtml
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView
import coil3.compose.AsyncImage
import com.ninatube.app.R
import com.ninatube.app.WatchState
import com.ninatube.app.data.Quality
import com.ninatube.app.data.Subtitle
import com.ninatube.app.data.VideoDetails
import com.ninatube.app.data.VideoItem

/**
 * @param videoOnly n'affiche que l'image : plein écran ou image dans l'image.
 * @param player emplacement de la vidéo, remplacé dans les tests.
 */
@Composable
fun WatchScreen(
    state: WatchState,
    videoOnly: Boolean,
    onBack: () -> Unit,
    onShare: () -> Unit,
    onQuality: (Quality) -> Unit,
    onSubtitle: (Subtitle?) -> Unit,
    favorite: Boolean,
    onFavorite: (Boolean) -> Unit,
    subscribed: Boolean,
    onSubscribe: (Boolean) -> Unit,
    onChannel: () -> Unit,
    onOpen: (VideoItem) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    player: @Composable (Modifier) -> Unit,
) {
    Column(modifier.fillMaxSize()) {
        // Même emplacement dans les deux cas, pour ne pas recréer la surface vidéo.
        val frame = if (videoOnly) Modifier.fillMaxSize() else Modifier.fillMaxWidth().aspectRatio(16f / 9f)
        Box(frame.background(Color.Black), Alignment.Center) {
            when {
                state.error != null -> Surface(color = Color.Transparent, contentColor = Color.White) {
                    Message(stringResource(state.error), onRetry)
                }
                state.details == null -> Loading()
                else -> player(Modifier.fillMaxSize())
            }
            if (!videoOnly) {
                IconButton(onBack, Modifier.align(Alignment.TopStart)) {
                    Icon(painterResource(R.drawable.ic_back), stringResource(R.string.back), tint = Color.White)
                }
            }
        }
        if (!videoOnly) {
            LazyColumn(Modifier.fillMaxSize()) {
                item {
                    Header(state, onShare, onQuality, onSubtitle, favorite, onFavorite, subscribed, onSubscribe, onChannel)
                }
                val related = state.details?.related.orEmpty()
                if (related.isNotEmpty()) {
                    item {
                        Text(
                            stringResource(R.string.related),
                            Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }
                    items(related) { VideoRow(it, onClick = { onOpen(it) }) }
                }
            }
        }
    }
}

@Composable
private fun Header(
    state: WatchState,
    onShare: () -> Unit,
    onQuality: (Quality) -> Unit,
    onSubtitle: (Subtitle?) -> Unit,
    favorite: Boolean,
    onFavorite: (Boolean) -> Unit,
    subscribed: Boolean,
    onSubscribe: (Boolean) -> Unit,
    onChannel: () -> Unit,
) {
    val details = state.details
    Column(Modifier.padding(16.dp), Arrangement.spacedBy(8.dp)) {
        Text(state.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        Text(
            if (details != null) metadata(null, details.viewCount, details.uploadedAt)
            else state.preview?.subtitle().orEmpty(),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (details?.channelRef != null) {
            ChannelHeader(details.channelRef, subscribed, onSubscribe, Modifier.clickable(onClick = onChannel))
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (details != null) {
                AssistChip(
                    onClick = { onFavorite(!favorite) },
                    label = { Text(stringResource(R.string.favorite)) },
                    leadingIcon = { ChipIcon(if (favorite) R.drawable.ic_favorite else R.drawable.ic_favorite_border) },
                )
            }
            if (details != null && state.quality != null) {
                ChoiceChip(
                    icon = R.drawable.ic_tune,
                    label = "${stringResource(R.string.quality)} : ${state.quality.label}",
                    choices = details.qualities,
                    selected = state.quality,
                    name = { it.label },
                    onSelect = onQuality,
                )
            }
            if (details != null && details.subtitles.isNotEmpty()) {
                val off = stringResource(R.string.subtitles_off)
                ChoiceChip(
                    icon = R.drawable.ic_subtitles,
                    label = state.subtitle?.label ?: stringResource(R.string.subtitles),
                    choices = listOf(null) + details.subtitles,
                    selected = state.subtitle,
                    name = { it?.label ?: off },
                    onSelect = onSubtitle,
                )
            }
            AssistChip(
                onClick = onShare,
                label = { Text(stringResource(R.string.share)) },
                leadingIcon = { ChipIcon(R.drawable.ic_share) },
            )
        }
        if (details != null && details.description.isNotBlank()) Description(details)
        HorizontalDivider()
    }
}

@Composable
private fun <T> ChoiceChip(
    icon: Int,
    label: String,
    choices: List<T>,
    selected: T,
    name: (T) -> String,
    onSelect: (T) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        AssistChip(
            onClick = { open = choices.size > 1 },
            label = { Text(label) },
            leadingIcon = { ChipIcon(icon) },
        )
        DropdownMenu(open, onDismissRequest = { open = false }) {
            choices.forEach {
                DropdownMenuItem(
                    text = { Text(name(it), fontWeight = if (it == selected) FontWeight.Bold else null) },
                    onClick = {
                        open = false
                        if (it != selected) onSelect(it)
                    },
                )
            }
        }
    }
}

@Composable
private fun ChipIcon(icon: Int) =
    Icon(painterResource(icon), contentDescription = null, Modifier.size(AssistChipDefaults.IconSize))

@Composable
private fun Description(details: VideoDetails) {
    var expanded by remember(details.url) { mutableStateOf(false) }
    val text = remember(details.description) { AnnotatedString.fromHtml(details.description) }
    SelectionContainer {
        Text(
            text,
            Modifier.fillMaxWidth().clickable { expanded = !expanded },
            style = MaterialTheme.typography.bodyMedium,
            maxLines = if (expanded) Int.MAX_VALUE else 3,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@OptIn(UnstableApi::class)
@Composable
fun VideoSurface(
    player: Player?,
    controls: Boolean,
    fullscreen: Boolean,
    onFullscreen: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    AndroidView(
        factory = { context ->
            PlayerView(context).apply {
                setShowPreviousButton(false)
                setShowNextButton(false)
                setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
            }
        },
        modifier = modifier,
        onRelease = { it.player = null },
        update = {
            it.player = player
            it.useController = controls
            it.setFullscreenButtonClickListener(onFullscreen)
            it.setFullscreenButtonState(fullscreen)
        },
    )
}

@Composable
fun MiniPlayer(
    title: String,
    thumbnailUrl: String?,
    playing: Boolean,
    onExpand: () -> Unit,
    onToggle: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(modifier.fillMaxWidth().clickable(onClick = onExpand), tonalElevation = 3.dp) {
        Row(Modifier.padding(8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            AsyncImage(thumbnailUrl, contentDescription = null, Modifier.size(80.dp, 45.dp).background(Color.Black))
            Text(
                title,
                Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            IconButton(onToggle) {
                if (playing) Icon(painterResource(R.drawable.ic_pause), stringResource(R.string.pause))
                else Icon(painterResource(R.drawable.ic_play), stringResource(R.string.play))
            }
            IconButton(onClose) { Icon(painterResource(R.drawable.ic_close), stringResource(R.string.close)) }
        }
    }
}
