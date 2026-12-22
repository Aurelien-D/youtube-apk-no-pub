package com.ninatube.app

import androidx.test.core.app.ApplicationProvider
import com.ninatube.app.data.Library
import com.ninatube.app.data.PersonalFeed
import com.ninatube.app.data.Segment
import com.ninatube.app.data.SegmentCategory
import com.ninatube.app.data.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class MainViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val repository = FakeRepository()
    private val context = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val library = Library(context, name = null, dispatcher)
    private val settings = Settings(context)
    private val sponsor = listOf(Segment(30_000, 60_000))

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel(maxHeight: Int = 1080) = MainViewModel(
        repository, library, PersonalFeed(repository, library), settings,
        { _, categories -> if (SegmentCategory.SPONSOR in categories) sponsor else emptyList() },
    ) { maxHeight }

    private val MainViewModel.playing get() = watch.value?.quality?.label

    @Test
    fun `charge l'accueil puis la page suivante sans doublon`() = runTest(dispatcher) {
        val vm = viewModel()
        assertTrue(vm.feed.value.loading)
        advanceUntilIdle()
        assertEquals(listOf(item(0), item(1)), vm.feed.value.items)
        vm.loadMore()
        advanceUntilIdle()
        assertEquals(listOf(item(0), item(1), item(2)), vm.feed.value.items)
        assertNull(vm.feed.value.next)
    }

    @Test
    fun `une recherche affiche ses resultats, un lien ouvre la video`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.submit("  chat ")
        advanceUntilIdle()
        assertEquals("chat", vm.feed.value.query)
        assertEquals(listOf(item(2)), vm.feed.value.items)

        vm.submit("https://youtu.be/aqz-KE-bpKQ")
        advanceUntilIdle()
        assertEquals(listOf("chat"), repository.searches)
        assertEquals(listOf("https://www.youtube.com/watch?v=aqz-KE-bpKQ"), repository.opened)
        assertNotNull(vm.watch.value?.details)
    }

    @Test
    fun `chaque demande de lecture n'est servie qu'une fois`() = runTest(dispatcher) {
        val vm = viewModel(maxHeight = 720)
        vm.open(item(0))
        advanceUntilIdle()
        val first = vm.playback.value!!
        assertEquals("720p", vm.playing)
        assertTrue(vm.consume(first))
        assertFalse(vm.consume(first))

        vm.selectQuality(first.details.qualities.last())
        val second = vm.playback.value!!
        assertEquals(first.details.qualities.last().source, second.spec.source)
        assertTrue(vm.consume(second))

        // La qualité choisie est conservée quand on redemande des adresses neuves.
        vm.onPlaybackError()
        assertEquals(R.string.error_playback, vm.watch.value?.error)
        vm.retryWatch()
        advanceUntilIdle()
        assertNull(vm.watch.value?.error)
        assertEquals("360p", vm.playing)
        assertTrue(vm.consume(vm.playback.value!!))

        // Fermer puis rouvrir relance bien la lecture.
        vm.close()
        vm.open(item(1))
        advanceUntilIdle()
        assertTrue(vm.consume(vm.playback.value!!))
    }

    @Test
    fun `reduire puis rouvrir la meme video ne la recharge pas`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.open(item(0))
        advanceUntilIdle()
        vm.collapse()
        assertEquals(false, vm.watch.value?.expanded)
        vm.open(item(0))
        assertEquals(true, vm.watch.value?.expanded)
        assertEquals(1, repository.opened.size)
    }

    @Test
    fun `les sponsors et les sous-titres choisis suivent la video`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.open(item(0))
        advanceUntilIdle()
        assertEquals(sponsor, vm.playback.value?.spec?.segments)
        assertNull(vm.playback.value?.spec?.subtitlePath)

        vm.selectSubtitle(french)
        advanceUntilIdle()
        assertEquals("/tmp/fr.ttml", vm.playback.value?.spec?.subtitlePath)

        // La langue est reprise à la vidéo suivante, et le sponsor n'est plus demandé.
        settings.setSkip(SegmentCategory.SPONSOR, false)
        vm.open(item(1))
        advanceUntilIdle()
        assertEquals(french, vm.watch.value?.subtitle)
        assertEquals("/tmp/fr.ttml", vm.playback.value?.spec?.subtitlePath)
        assertEquals(emptyList<Segment>(), vm.playback.value?.spec?.segments)
    }

    @Test
    fun `des sous-titres en echec n'empechent pas la lecture`() = runTest(dispatcher) {
        repository.failing += "fr"
        settings.setSubtitleLanguage("fr")
        val vm = viewModel()
        vm.open(item(0))
        advanceUntilIdle()
        assertNotNull(vm.playback.value)
        assertNull(vm.playback.value?.spec?.subtitlePath)
        assertNull(vm.watch.value?.subtitle)
    }

    @Test
    fun `une video reprend ou elle en etait, sauf historique coupe`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.open(item(0))
        advanceUntilIdle()
        assertEquals(0L, vm.playback.value?.startMs)
        library.savePosition(item(0).url, 120_000)
        vm.close()
        vm.open(item(0))
        advanceUntilIdle()
        assertEquals(120_000L, vm.playback.value?.startMs)

        settings.setKeepHistory(false)
        vm.open(item(1))
        advanceUntilIdle()
        assertEquals(listOf(item(0).url), library.history.value.map { it.url })
    }

    @Test
    fun `une erreur est expliquee et on peut reessayer`() = runTest(dispatcher) {
        repository.failure = ReCaptchaException("bloqué", "https://www.youtube.com")
        val vm = viewModel()
        advanceUntilIdle()
        assertEquals(R.string.error_blocked, vm.feed.value.error)
        repository.failure = null
        vm.retryFeed()
        advanceUntilIdle()
        assertNull(vm.feed.value.error)
        assertEquals(2, vm.feed.value.items.size)
    }
}
