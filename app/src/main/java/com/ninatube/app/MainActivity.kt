package com.ninatube.app

import android.app.PictureInPictureParams
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.ConnectivityManager
import android.os.Build
import android.os.Bundle
import android.util.Rational
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.core.net.toUri
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.ninatube.app.data.YouTubeLinks
import com.ninatube.app.playback.PlaybackService
import com.ninatube.app.ui.BrowseScreen
import com.ninatube.app.ui.MiniPlayer
import com.ninatube.app.ui.NinaTubeTheme
import com.ninatube.app.ui.VideoSurface
import com.ninatube.app.ui.WatchScreen
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels {
        viewModelFactory {
            initializer { MainViewModel((application as NinaTubeApp).repository, ::defaultMaxHeight) }
        }
    }

    private var controller by mutableStateOf<MediaController?>(null)
    private var isPlaying by mutableStateOf(false)
    private var current by mutableStateOf<MediaItem?>(null)
    private var inPictureInPicture by mutableStateOf(false)

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(playing: Boolean) {
            isPlaying = playing
            if (playing) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            current = mediaItem
        }

        override fun onPlayerError(error: PlaybackException) = viewModel.onPlaybackError()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        connectToPlayer()
        if (savedInstanceState == null) handle(intent)
        setContent { NinaTubeTheme { Content() } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    override fun onDestroy() {
        controller?.release()
        controller = null
        super.onDestroy()
    }

    private fun connectToPlayer() {
        lifecycleScope.launch {
            val token = SessionToken(this@MainActivity, ComponentName(this@MainActivity, PlaybackService::class.java))
            val connected = MediaController.Builder(this@MainActivity, token).buildAsync().await()
            connected.addListener(playerListener)
            playerListener.onIsPlayingChanged(connected.isPlaying)
            current = connected.currentMediaItem
            controller = connected
        }
    }

    /** Lien ouvert ou texte partagé depuis une autre application. */
    private fun handle(intent: Intent) {
        val text = when (intent.action) {
            Intent.ACTION_VIEW -> intent.dataString
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)
            else -> null
        } ?: return
        if (YouTubeLinks.findVideo(text) == null && YouTubeLinks.isYouTubeLink(text)) {
            Toast.makeText(this, R.string.error_not_video, Toast.LENGTH_LONG).show()
        } else {
            viewModel.submit(text)
        }
    }

    @Composable
    private fun Content() {
        val watch by viewModel.watch.collectAsStateWithLifecycle()
        val feed by viewModel.feed.collectAsStateWithLifecycle()
        val suggestions by viewModel.suggestions.collectAsStateWithLifecycle()
        val request by viewModel.playback.collectAsStateWithLifecycle()

        LaunchedEffect(controller, request) {
            val player = controller ?: return@LaunchedEffect
            request?.takeIf(viewModel::consume)?.let { start(player, it) }
        }

        val expanded = watch?.takeIf { it.expanded }
        var fullscreenRequested by rememberSaveable { mutableStateOf(false) }
        val configuration = LocalConfiguration.current
        val phone = configuration.smallestScreenWidthDp < 600
        val landscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val fullscreen = expanded != null && (fullscreenRequested || (phone && landscape))
        val videoOnly = fullscreen || (expanded != null && inPictureInPicture)

        fun setFullscreen(enabled: Boolean) {
            fullscreenRequested = enabled
            if (phone) {
                requestedOrientation = if (enabled) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            }
        }

        LaunchedEffect(fullscreen) { setSystemBarsHidden(fullscreen) }
        LaunchedEffect(expanded == null) {
            if (expanded == null) {
                fullscreenRequested = false
                requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        }
        LaunchedEffect(expanded != null, isPlaying) { updateAutoPictureInPicture(expanded != null && isPlaying) }

        BackHandler(enabled = expanded != null) {
            if (fullscreen) setFullscreen(false) else viewModel.collapse()
        }

        Surface(Modifier.fillMaxSize()) {
            if (expanded != null) {
                WatchScreen(
                    state = expanded,
                    videoOnly = videoOnly,
                    onBack = viewModel::collapse,
                    onShare = { share(expanded.url, expanded.title) },
                    onQuality = viewModel::selectQuality,
                    onOpen = viewModel::open,
                    onRetry = viewModel::retryWatch,
                    modifier = if (videoOnly) Modifier.background(Color.Black) else Modifier.safeDrawingPadding(),
                ) { modifier ->
                    VideoSurface(controller, !inPictureInPicture, fullscreen, ::setFullscreen, modifier)
                }
            } else {
                Column(Modifier.safeDrawingPadding()) {
                    BrowseScreen(
                        feed = feed,
                        suggestions = suggestions,
                        onQueryChange = viewModel::onQueryChanged,
                        onSubmit = viewModel::submit,
                        onDismissSuggestions = viewModel::clearSuggestions,
                        onCategory = viewModel::showCategory,
                        onOpen = viewModel::open,
                        onLoadMore = viewModel::loadMore,
                        onRetry = viewModel::retryFeed,
                        modifier = Modifier.weight(1f),
                    )
                    val playing = current
                    if (playing != null) {
                        MiniPlayer(
                            title = playing.mediaMetadata.title?.toString().orEmpty(),
                            thumbnailUrl = playing.mediaMetadata.artworkUri?.toString(),
                            playing = isPlaying,
                            // Sans état : l'application a été relancée pendant que le son continuait.
                            onExpand = { if (watch != null) viewModel.expand() else viewModel.open(playing.mediaId) },
                            onToggle = { controller?.run { if (isPlaying) pause() else play() } },
                            onClose = {
                                controller?.run { stop(); clearMediaItems() }
                                viewModel.close()
                            },
                        )
                    }
                }
            }
        }
    }

    private fun start(player: MediaController, request: PlaybackRequest) {
        val details = request.details
        // Même vidéo : changement de qualité ou nouvel essai, on reprend où on en était.
        val position = if (player.currentMediaItem?.mediaId == details.url && !details.isLive) player.currentPosition else 0
        val item = MediaItem.Builder()
            .setMediaId(details.url)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(details.title)
                    .setArtist(details.channel)
                    .setArtworkUri(details.thumbnailUrl?.toUri())
                    .build(),
            )
            .setRequestMetadata(MediaItem.RequestMetadata.Builder().setExtras(request.quality.source.toBundle()).build())
            .build()
        if (details.isLive) player.setMediaItem(item) else player.setMediaItem(item, position)
        player.prepare()
        player.play()
    }

    /** 1080p en Wi-Fi, 720p sur un réseau facturé à la consommation. */
    private fun defaultMaxHeight(): Int =
        if (getSystemService(ConnectivityManager::class.java).isActiveNetworkMetered) 720 else 1080

    private fun share(url: String, title: String) {
        val send = Intent(Intent.ACTION_SEND)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_SUBJECT, title)
            .putExtra(Intent.EXTRA_TEXT, url)
        startActivity(Intent.createChooser(send, null))
    }

    private fun setSystemBarsHidden(hidden: Boolean) {
        WindowCompat.getInsetsController(window, window.decorView).run {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (hidden) hide(WindowInsetsCompat.Type.systemBars()) else show(WindowInsetsCompat.Type.systemBars())
        }
    }

    private val supportsPictureInPicture
        get() = packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)

    private fun updateAutoPictureInPicture(enabled: Boolean) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || !supportsPictureInPicture) return
        setPictureInPictureParams(pictureInPictureParams().setAutoEnterEnabled(enabled).build())
    }

    private fun pictureInPictureParams() = PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9))

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        // Depuis Android 12, le système s'en charge (updateAutoPictureInPicture).
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S || !supportsPictureInPicture) return
        if (isPlaying && viewModel.watch.value?.expanded == true) {
            enterPictureInPictureMode(pictureInPictureParams().build())
        }
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        inPictureInPicture = isInPictureInPictureMode
        // Fenêtre flottante fermée par l'utilisateur, et non agrandie : il veut arrêter.
        if (!isInPictureInPictureMode && lifecycle.currentState == Lifecycle.State.CREATED) controller?.pause()
    }
}
