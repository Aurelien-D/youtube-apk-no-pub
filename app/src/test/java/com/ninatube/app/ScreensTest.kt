package com.ninatube.app

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import coil3.ColorImage
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import coil3.decode.DataSource
import coil3.intercept.Interceptor
import coil3.request.SuccessResult
import com.ninatube.app.data.ChannelRef
import com.ninatube.app.data.Quality
import com.ninatube.app.data.SettingsState
import com.ninatube.app.data.Subtitle
import com.ninatube.app.ui.BottomBar
import com.ninatube.app.ui.BrowseScreen
import com.ninatube.app.ui.ChannelScreen
import com.ninatube.app.ui.LibraryScreen
import com.ninatube.app.ui.MiniPlayer
import com.ninatube.app.ui.NinaTubeTheme
import com.ninatube.app.ui.SettingsContent
import com.ninatube.app.ui.SubscriptionsScreen
import com.ninatube.app.ui.Tab
import com.ninatube.app.ui.WatchScreen
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Affiche les vrais écrans avec des données factices ; les images vont dans build/screens. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = android.app.Application::class, qualifiers = "fr-w411dp-h891dp-night-xhdpi")
class ScreensTest {
    @get:Rule
    val compose = createComposeRule()

    @OptIn(DelicateCoilApi::class)
    @Before
    fun fakeImages() {
        val colors = listOf(0xFF3E6B64, 0xFF8A5A44, 0xFF4B5C8A)
        SingletonImageLoader.setUnsafe(
            ImageLoader.Builder(ApplicationProvider.getApplicationContext()).components {
                add(Interceptor { chain ->
                    val n = chain.request.data.toString().substringAfterLast('/').toIntOrNull() ?: 0
                    SuccessResult(ColorImage(colors[n % 3].toInt(), 16, 9), chain.request, DataSource.MEMORY)
                })
            }.build(),
        )
    }

    private fun show(content: @Composable () -> Unit) =
        compose.setContent { NinaTubeTheme(dynamic = false) { Surface(content = content) } }

    private fun save(name: String) {
        compose.waitForIdle()
        val file = File("build/screens/$name.png").apply { parentFile!!.mkdirs() }
        file.outputStream().use {
            compose.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Composable
    private fun Browse(feed: FeedState, onSubmit: (String) -> Unit = {}, modifier: Modifier = Modifier) =
        BrowseScreen(feed, emptyList(), {}, onSubmit, {}, {}, {}, {}, {}, modifier)

    @Test
    fun `accueil avec mini-lecteur`() {
        show {
            Column {
                Browse(FeedState(items = listOf(item(0), item(1), item(2, live = true))), modifier = Modifier.weight(1f))
                MiniPlayer(item(2).title, item(2).thumbnailUrl, playing = true, {}, {}, {})
                BottomBar(Tab.HOME) {}
            }
        }
        compose.onNodeWithText("Podcasts").assertIsDisplayed()
        save("accueil")
    }

    @Test
    fun `recherche au clavier`() {
        val submitted = mutableListOf<String>()
        show { Browse(FeedState(items = listOf(item(0))), submitted::add) }
        compose.onNode(hasSetTextAction()).performTextInput("chat")
        compose.onNode(hasSetTextAction()).performImeAction()
        assertEquals(listOf("chat"), submitted)
    }

    @Test
    fun `lecture et choix de la qualite`() {
        val details = videoDetails()
        var chosen: Quality? = null
        var subtitle: Subtitle? = null
        show {
            WatchScreen(
                WatchState(details.url, details = details, quality = details.qualities[0]),
                videoOnly = false, {}, {}, { chosen = it }, { subtitle = it },
                favorite = true, {}, subscribed = false, {}, {}, {}, {},
            ) {}
        }
        compose.onNodeWithText("Vidéos similaires").assertIsDisplayed()
        save("lecture")
        compose.onNodeWithText("Qualité : 1080p").performClick()
        compose.onNodeWithText("720p").performClick()
        assertEquals("720p", chosen?.label)
        compose.onNodeWithText("Sous-titres").performClick()
        compose.onNodeWithText("Français").performClick()
        assertEquals(french, subtitle)
    }

    @Test
    fun `erreur avec bouton reessayer`() {
        var retried = false
        show {
            WatchScreen(
                WatchState("u", preview = item(0), error = R.string.error_blocked),
                videoOnly = false, {}, {}, {}, {},
                favorite = false, {}, subscribed = false, {}, {}, {}, { retried = true },
            ) {}
        }
        save("erreur")
        compose.onNodeWithText("Réessayer").performClick()
        assertEquals(true, retried)
    }

    @Test
    fun `abonnements, chaine, bibliotheque et reglages`() {
        val channels = listOf(channel, ChannelRef("b", "Cuisine simple", "https://img/1"), ChannelRef("c", "Sentiers", "https://img/2"))
        val videos = listOf(item(0), item(1), item(2)).mapIndexed { n, it ->
            it.copy(viewCount = 0, uploadedAt = null, publishedAt = System.currentTimeMillis() - (n + 1) * 5 * 3_600_000L)
        }
        var page by mutableStateOf(0)
        show {
            when (page) {
                0 -> SubscriptionsScreen(channels, SubscriptionFeedState(videos), {}, {}, {})
                1 -> ChannelScreen(ChannelState(channel, 1_260_000, videos, loading = false), true, {}, {}, {}, {}, {})
                2 -> LibraryScreen(emptyList(), videos.map { it.copy(progress = 0.4f) }, SettingsState(), {}, {}, { _, _ -> }, {})
                else -> SettingsContent(SettingsState(), { _, _ -> }, {})
            }
        }
        compose.onNodeWithText("Cuisine simple").assertIsDisplayed()
        save("abonnements")
        page = 1
        compose.onNodeWithText("Abonné").assertIsDisplayed()
        save("chaine")
        page = 2
        compose.onNodeWithText("Aucun favori", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Historique").performClick()
        compose.onNodeWithText("Effacer l'historique").assertIsDisplayed()
        save("historique")
        page = 3
        compose.onNodeWithText("Sponsors").assertIsDisplayed()
        save("reglages")
    }
}
