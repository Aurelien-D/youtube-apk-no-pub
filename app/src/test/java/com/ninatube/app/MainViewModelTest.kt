package com.ninatube.app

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

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel(maxHeight: Int = 1080) = MainViewModel(repository) { maxHeight }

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
        assertEquals("720p", first.quality.label)
        assertTrue(vm.consume(first))
        assertFalse(vm.consume(first))

        vm.selectQuality(first.details.qualities.last())
        val second = vm.playback.value!!
        assertEquals("360p", second.quality.label)
        assertTrue(vm.consume(second))

        // La qualité choisie est conservée quand on redemande des adresses neuves.
        vm.onPlaybackError()
        assertEquals(R.string.error_playback, vm.watch.value?.error)
        vm.retryWatch()
        advanceUntilIdle()
        assertNull(vm.watch.value?.error)
        assertEquals("360p", vm.playback.value?.quality?.label)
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
