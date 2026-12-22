package com.ninatube.app.ui

import android.media.AudioManager
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.ninatube.app.R
import com.ninatube.app.playback.GestureActions
import com.ninatube.app.playback.PlayerGestures
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/** L'image, les boutons du lecteur et les gestes : voir [GestureActions]. */
@OptIn(UnstableApi::class)
@Composable
fun VideoSurface(
    player: Player?,
    controls: Boolean,
    fullscreen: Boolean,
    onFullscreen: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val window = LocalActivity.current?.window
    val currentPlayer by rememberUpdatedState(player)
    // Le texte change à chaque geste ; le compteur relance l'effacement même si le texte est identique.
    var hint by remember { mutableStateOf<Pair<String, Int>?>(null) }
    var hintCount by remember { mutableStateOf(0) }
    // Choix gardé d'une vidéo à l'autre, tant que l'écran de lecture reste ouvert.
    var fill by rememberSaveable { mutableStateOf(false) }

    fun show(text: String) {
        hint = text to ++hintCount
    }

    LaunchedEffect(hint) {
        if (hint == null) return@LaunchedEffect
        delay(700)
        hint = null
    }

    Box(modifier) {
        AndroidView(
            factory = { viewContext ->
                val view = PlayerView(viewContext).apply {
                    setShowPreviousButton(false)
                    setShowNextButton(false)
                    setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                }
                val audio = context.getSystemService(AudioManager::class.java)
                val gestures = PlayerGestures(viewContext, object : GestureActions {
                    private var normalSpeed = PlaybackParameters.DEFAULT
                    private var volume = 0f

                    override fun toggleControls() {
                        if (!view.useController) return
                        if (view.isControllerFullyVisible) view.hideController() else view.showController()
                    }

                    override fun togglePlay() {
                        currentPlayer?.run { if (isPlaying) pause() else play() }
                    }

                    override fun jump(forward: Boolean) {
                        val target = currentPlayer ?: return
                        if (forward) target.seekForward() else target.seekBack()
                        show(if (forward) "+10 s" else "−10 s")
                    }

                    override fun fast(enabled: Boolean) {
                        val target = currentPlayer ?: return
                        if (enabled) {
                            normalSpeed = target.playbackParameters
                            target.setPlaybackSpeed(2f)
                            show(context.getString(R.string.faster))
                        } else {
                            target.playbackParameters = normalSpeed
                        }
                    }

                    override fun fill(enabled: Boolean) {
                        if (fill != enabled) show(context.getString(if (enabled) R.string.fill_screen else R.string.whole_picture))
                        fill = enabled
                    }

                    override fun volume(change: Float) {
                        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                        val system = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
                        // Le volume du système avance par crans : on garde la valeur exacte entre deux.
                        if ((volume * max).roundToInt() != system) volume = system.toFloat() / max
                        volume = (volume + change).coerceIn(0f, 1f)
                        audio.setStreamVolume(AudioManager.STREAM_MUSIC, (volume * max).roundToInt(), 0)
                        show(context.getString(R.string.volume, (volume * 100).toInt()))
                    }

                    override fun brightness(change: Float) {
                        val attributes = window?.attributes ?: return
                        val current = attributes.screenBrightness.takeIf { it >= 0 }
                            ?: (Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128) / 255f)
                        attributes.screenBrightness = (current + change).coerceIn(0.01f, 1f)
                        window.attributes = attributes
                        show(context.getString(R.string.brightness, (attributes.screenBrightness * 100).toInt()))
                    }
                })
                view.setOnTouchListener(gestures)
                view.tag = gestures
                view
            },
            // Sans quoi la vue prendrait la taille de l'image, collée en haut à gauche.
            modifier = Modifier.fillMaxSize(),
            onRelease = {
                it.player = null
                // Rend à l'appareil sa luminosité habituelle.
                window?.run {
                    attributes = attributes.apply { screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE }
                }
            },
            update = {
                it.player = player
                it.useController = controls
                it.setFullscreenButtonClickListener(onFullscreen)
                it.setFullscreenButtonState(fullscreen)
                (it.tag as PlayerGestures).fullscreen = fullscreen
                it.resizeMode =
                    if (fullscreen && fill) AspectRatioFrameLayout.RESIZE_MODE_ZOOM else AspectRatioFrameLayout.RESIZE_MODE_FIT
            },
        )
        hint?.let { (text, _) ->
            Text(
                text,
                Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 24.dp)
                    .background(Color(0xB3000000), CircleShape)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                color = Color.White,
                style = MaterialTheme.typography.titleMedium,
            )
        }
    }
}
