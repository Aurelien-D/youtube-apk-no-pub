package com.ninatube.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridItemSpanScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.ninatube.app.R
import com.ninatube.app.data.VideoItem

/** Grandes vignettes, sur une colonne au téléphone et plusieurs sur tablette ; demande la suite en approchant de la fin. */
@Composable
fun VideoFeed(
    items: List<VideoItem>,
    onOpen: (VideoItem) -> Unit,
    modifier: Modifier = Modifier,
    loadingMore: Boolean = false,
    onLoadMore: () -> Unit = {},
    header: (@Composable () -> Unit)? = null,
) {
    val list = rememberLazyGridState()
    val nearEnd by remember {
        derivedStateOf {
            val last = list.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            last >= list.layoutInfo.totalItemsCount - 5
        }
    }
    LaunchedEffect(nearEnd, items.size) { if (nearEnd) onLoadMore() }
    val fullWidth: LazyGridItemSpanScope.() -> GridItemSpan = { GridItemSpan(maxLineSpan) }
    LazyVerticalGrid(GridCells.Adaptive(280.dp), modifier.fillMaxSize(), list) {
        if (header != null) item(span = fullWidth) { header() }
        items(items, key = VideoItem::url) { VideoCard(it, onClick = { onOpen(it) }) }
        if (loadingMore) item(span = fullWidth) { Loading() }
    }
}

/** Grande vignette, pour l'accueil et la recherche. */
@Composable
fun VideoCard(item: VideoItem, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp)) {
        Thumbnail(item, Modifier.fillMaxWidth())
        Text(
            item.title,
            Modifier.padding(top = 10.dp),
            style = MaterialTheme.typography.titleMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Subtitle(item)
    }
}

/** Petite vignette, pour les rangées qui défilent sur le côté. */
@Composable
fun VideoTile(item: VideoItem, onClick: () -> Unit) {
    Column(Modifier.width(196.dp).clickable(onClick = onClick).padding(8.dp)) {
        Thumbnail(item, Modifier.fillMaxWidth())
        Text(
            item.title,
            Modifier.padding(top = 6.dp),
            style = MaterialTheme.typography.titleSmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Ligne compacte, pour les vidéos similaires. */
@Composable
fun VideoRow(item: VideoItem, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Thumbnail(item, Modifier.width(150.dp))
        Column(Modifier.weight(1f)) {
            Text(
                item.title,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Subtitle(item)
        }
    }
}

@Composable
private fun Subtitle(item: VideoItem) = Text(
    item.subtitle(),
    Modifier.padding(top = 2.dp),
    style = MaterialTheme.typography.bodySmall,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    maxLines = 2,
    overflow = TextOverflow.Ellipsis,
)

@Composable
private fun Thumbnail(item: VideoItem, modifier: Modifier) {
    Box(
        modifier
            .aspectRatio(16f / 9f)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
    ) {
        AsyncImage(item.thumbnailUrl, contentDescription = null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        val badge = when {
            item.isLive -> stringResource(R.string.live)
            item.durationSeconds > 0 -> formatDuration(item.durationSeconds)
            else -> null
        }
        if (badge != null) {
            Text(
                badge,
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(6.dp)
                    .background(if (item.isLive) Color(0xFFB3261E) else Color(0xCC000000), RoundedCornerShape(4.dp))
                    .padding(horizontal = 5.dp, vertical = 1.dp),
                color = Color.White,
                style = MaterialTheme.typography.labelMedium,
            )
        }
        if (item.progress != null) {
            LinearProgressIndicator(
                progress = { item.progress },
                modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth(),
                drawStopIndicator = {},
            )
        }
    }
}

@Composable
fun Loading(modifier: Modifier = Modifier) =
    Box(modifier.fillMaxWidth().padding(32.dp), Alignment.Center) { CircularProgressIndicator() }

@Composable
fun Message(text: String, onRetry: (() -> Unit)?, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxWidth().padding(32.dp),
        Arrangement.spacedBy(16.dp),
        Alignment.CenterHorizontally,
    ) {
        Text(text, textAlign = TextAlign.Center)
        if (onRetry != null) Button(onRetry) { Text(stringResource(R.string.retry)) }
    }
}
