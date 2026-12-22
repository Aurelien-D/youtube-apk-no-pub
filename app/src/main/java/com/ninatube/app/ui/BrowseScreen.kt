package com.ninatube.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.ninatube.app.FeedState
import com.ninatube.app.R
import com.ninatube.app.data.Category
import com.ninatube.app.data.VideoItem

private fun Category.label() = when (this) {
    Category.FOR_YOU -> R.string.category_for_you
    Category.PODCASTS -> R.string.category_podcasts
    Category.MUSIC -> R.string.category_music
    Category.GAMING -> R.string.category_gaming
    Category.LIVE -> R.string.category_live
    Category.MOVIES -> R.string.category_movies
}

@Composable
fun BrowseScreen(
    feed: FeedState,
    /** Vidéos commencées, proposées en tête de l'accueil personnel. */
    unfinished: List<VideoItem>,
    suggestions: List<String>,
    onQueryChange: (String) -> Unit,
    onSubmit: (String) -> Unit,
    onDismissSuggestions: () -> Unit,
    onCategory: (Category) -> Unit,
    onOpen: (VideoItem) -> Unit,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val focus = LocalFocusManager.current
    var text by rememberSaveable { mutableStateOf("") }
    var searching by remember { mutableStateOf(false) }

    fun submit(query: String) {
        text = query
        focus.clearFocus()
        onSubmit(query)
    }

    fun leaveSearch() {
        text = ""
        focus.clearFocus()
        onDismissSuggestions()
        if (feed.query != null) onCategory(feed.category)
    }

    BackHandler(enabled = searching || feed.query != null) { leaveSearch() }

    Column(modifier.fillMaxSize()) {
        TextField(
            value = text,
            onValueChange = {
                text = it
                onQueryChange(it)
            },
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .widthIn(max = 720.dp)
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .onFocusChanged { searching = it.isFocused },
            placeholder = { Text(stringResource(R.string.search_hint), maxLines = 1) },
            leadingIcon = { Icon(painterResource(R.drawable.ic_search), stringResource(R.string.search)) },
            trailingIcon = {
                if (text.isNotEmpty()) {
                    IconButton(onClick = ::leaveSearch) {
                        Icon(painterResource(R.drawable.ic_close), stringResource(R.string.clear))
                    }
                }
            },
            singleLine = true,
            shape = CircleShape,
            colors = TextFieldDefaults.colors(
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
            ),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { submit(text) }),
        )

        if (searching && suggestions.isNotEmpty()) {
            LazyColumn(Modifier.fillMaxSize()) {
                items(suggestions) { suggestion ->
                    Text(
                        suggestion,
                        Modifier
                            .fillMaxWidth()
                            .clickable { submit(suggestion) }
                            .padding(horizontal = 24.dp, vertical = 14.dp),
                    )
                }
            }
            return@Column
        }

        if (feed.query == null) {
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                Arrangement.spacedBy(8.dp),
            ) {
                Category.entries.forEach {
                    FilterChip(
                        selected = it == feed.category,
                        onClick = { onCategory(it) },
                        label = { Text(stringResource(it.label())) },
                    )
                }
            }
        }

        val personal = feed.query == null && feed.category == Category.FOR_YOU
        val header: (@Composable () -> Unit)? =
            if (personal && unfinished.isNotEmpty()) ({ Unfinished(unfinished, onOpen) }) else null
        when {
            feed.loading -> Loading()
            feed.error != null -> Message(stringResource(feed.error), onRetry)
            feed.items.isEmpty() && header == null ->
                Message(stringResource(if (personal) R.string.empty_for_you else R.string.no_results), onRetry)
            else -> VideoFeed(feed.items, onOpen, loadingMore = feed.loadingMore, onLoadMore = onLoadMore, header = header)
        }
    }
}

@Composable
private fun Unfinished(videos: List<VideoItem>, onOpen: (VideoItem) -> Unit) {
    Column(Modifier.padding(vertical = 8.dp)) {
        Text(
            stringResource(R.string.continue_watching),
            Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            style = MaterialTheme.typography.titleMedium,
        )
        LazyRow(contentPadding = PaddingValues(horizontal = 8.dp)) {
            items(videos, key = VideoItem::url) { VideoTile(it, onClick = { onOpen(it) }) }
        }
    }
}
