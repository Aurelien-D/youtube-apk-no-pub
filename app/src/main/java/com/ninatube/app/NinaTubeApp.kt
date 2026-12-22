package com.ninatube.app

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import com.ninatube.app.data.Library
import com.ninatube.app.data.OkHttpDownloader
import com.ninatube.app.data.PersonalFeed
import com.ninatube.app.data.Settings
import com.ninatube.app.data.SponsorBlock
import com.ninatube.app.data.Updater
import com.ninatube.app.data.YouTubeRepository
import okhttp3.OkHttpClient
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization
import java.io.File
import java.util.Locale
import java.util.concurrent.TimeUnit

class NinaTubeApp : Application(), SingletonImageLoader.Factory {
    val repository by lazy { YouTubeRepository(File(cacheDir, "subtitles"), hideShorts = { settings.state.value.hideShorts }) }
    val library by lazy { Library(this) }
    val settings by lazy { Settings(this) }
    val personalFeed by lazy { PersonalFeed(repository, library) }
    val updater by lazy { Updater(this, httpClient) }
    val sponsorBlock by lazy { SponsorBlock(httpClient) }

    private val httpClient by lazy {
        OkHttpClient.Builder().readTimeout(30, TimeUnit.SECONDS).build()
    }

    override fun onCreate() {
        super.onCreate()
        val locale = Locale.getDefault()
        val country = locale.country.ifEmpty { "FR" }
        NewPipe.init(
            OkHttpDownloader(httpClient),
            Localization(locale.language.ifEmpty { "fr" }, country),
            ContentCountry(country),
        )
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components { add(OkHttpNetworkFetcherFactory(callFactory = { httpClient })) }
            .crossfade(true)
            .build()
}
