package com.ninatube.app

import androidx.test.core.app.ApplicationProvider
import com.ninatube.app.data.ChannelRef
import com.ninatube.app.data.Library
import com.ninatube.app.data.PersonalFeed
import com.ninatube.app.data.TakeoutData
import com.ninatube.app.data.WatchedVideo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class LibraryTest {
    private val dispatcher = StandardTestDispatcher()
    private var clock = 0L
    private val library = Library(ApplicationProvider.getApplicationContext(), name = null, dispatcher) { ++clock }
    private val video = item(0).copy(durationSeconds = 600)

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `favoris et historique sont independants`() = runTest(dispatcher) {
        library.setFavorite(video, true)
        library.recordWatch(video)
        library.recordWatch(item(1))
        advanceUntilIdle()
        assertEquals(listOf(video.url), library.favorites.value.map { it.url })
        assertEquals(listOf(item(1).url, video.url), library.history.value.map { it.url })

        library.clearHistory()
        advanceUntilIdle()
        assertEquals(emptyList<Any>(), library.history.value)
        assertEquals(video.title, library.favorites.value.single().title)

        library.setFavorite(video, false)
        advanceUntilIdle()
        assertEquals(emptyList<Any>(), library.favorites.value)
    }

    @Test
    fun `la position est reprise sauf au tout debut et a la fin`() = runTest(dispatcher) {
        library.savePosition(video.url, 60_000)
        assertEquals("pas encore dans l'historique", 0, library.resumePosition(video.url))
        library.recordWatch(video)
        listOf(5_000L to 0L, 300_000L to 300_000L, 590_000L to 0L).forEach { (saved, resumed) ->
            library.savePosition(video.url, saved)
            advanceUntilIdle()
            assertEquals(resumed, library.resumePosition(video.url))
        }
        library.savePosition(video.url, 300_000)
        library.recordWatch(video)
        advanceUntilIdle()
        assertEquals(0.5f, library.history.value.single().progress)
    }

    @Test
    fun `l'historique garde les 5000 dernieres videos`() = runTest(dispatcher) {
        library.setFavorite(item(0), true)
        repeat(5005) { library.recordWatch(item(it)) }
        advanceUntilIdle()
        assertEquals(5000, library.history.value.size)
        assertEquals(item(5004).url, library.history.value.first().url)
        assertEquals("un favori ancien reste", item(0).url, library.favorites.value.single().url)
    }

    @Test
    fun `les nouveautes sont triees et une chaine en panne ne bloque pas les autres`() = runTest(dispatcher) {
        val repository = FakeRepository()
        val other = ChannelRef("b", "Sentiers", null)
        val old = item(0).copy(publishedAt = 10)
        val recent = item(1).copy(publishedAt = 20)
        repository.latest = mapOf(channel.name to listOf(old), other.name to listOf(recent))
        library.setSubscribed(channel, true)
        library.setSubscribed(other, true)
        advanceUntilIdle()
        assertEquals(listOf(channel, other), library.subscriptions.value)

        var time = 0L
        val vm = LibraryViewModel(repository, library, PersonalFeed(repository, library) { time })
        vm.refresh(force = false)
        advanceUntilIdle()
        assertEquals(listOf(recent, old), vm.feed.value.items)

        vm.refresh(force = false)
        advanceUntilIdle()
        assertEquals("rien de neuf à demander", 2, repository.refreshed.size)

        time = 3_600_000
        repository.failing += other.name
        vm.refresh(force = false)
        advanceUntilIdle()
        assertEquals(4, repository.refreshed.size)
        assertEquals("les vidéos connues restent", listOf(recent, old), vm.feed.value.items)
        assertNull(vm.feed.value.error)
    }

    @Test
    fun `la page d'une chaine garde son adresse d'abonnement`() = runTest(dispatcher) {
        val vm = LibraryViewModel(FakeRepository(), library, PersonalFeed(FakeRepository(), library))
        vm.openChannel(channel)
        advanceUntilIdle()
        assertEquals(channel.url, vm.channel.value?.ref?.url)
        vm.loadMoreOfChannel()
        advanceUntilIdle()
        assertEquals(listOf(item(0), item(1), item(2)), vm.channel.value?.items)
        vm.closeChannel()
        assertNull(vm.channel.value)
    }

    @Test
    fun `un import complete la bibliotheque sans rien ecraser`() = runTest(dispatcher) {
        clock = 1_000_000
        library.recordWatch(video)
        library.savePosition(video.url, 300_000)
        library.setSubscribed(channel, true)
        advanceUntilIdle()
        val data = TakeoutData(
            listOf(WatchedVideo(item(1), null), WatchedVideo(item(2), null), WatchedVideo(video.copy(durationSeconds = 0), null)),
            listOf(channel.copy(name = "Ancien nom", avatarUrl = null), ChannelRef("b", "Sentiers", null)),
        )
        repeat(2) { library.import(data) }
        assertEquals(listOf(video.url, item(1).url, item(2).url), library.history.value.map { it.url })
        assertEquals("la position est gardée", 0.5f, library.history.value.first().progress)
        assertEquals(listOf(channel, ChannelRef("b", "Sentiers", null)), library.subscriptions.value)
    }

    @Test
    fun `l'accueil propose les chaines suivies et les plus regardees, sans les videos vues`() = runTest(dispatcher) {
        val repository = FakeRepository()
        val often = item(1).copy(channelUrl = "souvent", channel = "Cuisine simple")
        library.recordWatch(often)
        library.recordWatch(often.copy(url = "vue"))
        library.recordWatch(item(2).copy(channelUrl = "une-fois", channel = "Sentiers"))
        advanceUntilIdle()
        val feed = PersonalFeed(repository, library)
        val new = item(4).copy(publishedAt = 5)
        repository.latest = mapOf(
            "Cuisine simple" to listOf(often, new),
            channel.name to (10..19).map { item(it).copy(publishedAt = it.toLong()) },
        )
        library.setSubscribed(channel, true)
        advanceUntilIdle()
        assertEquals(true, feed.isAvailable())
        val items = feed.forYou()
        assertEquals("quatre vidéos au plus par chaîne", 5, items.size)
        assertEquals(new, items.last())
        assertEquals(false, "Sentiers" in repository.refreshed)
    }
}
