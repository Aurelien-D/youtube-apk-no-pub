package com.ninatube.app.data

import android.os.Bundle

/** Une vidéo dans une liste (accueil, recherche, vidéos similaires). */
data class VideoItem(
    val url: String,
    val title: String,
    val channel: String,
    val thumbnailUrl: String?,
    val durationSeconds: Long,
    val viewCount: Long,
    val uploadedAt: String?,
    val isLive: Boolean,
    val channelUrl: String? = null,
    /** Date exacte en millisecondes, quand la source la donne à la place de [uploadedAt]. */
    val publishedAt: Long? = null,
    /** Part déjà regardée, de 0 à 1. */
    val progress: Float? = null,
)

/** Une page de résultats ; [next] est opaque et vaut null sur la dernière page. */
data class VideoPage(val items: List<VideoItem>, val next: PageToken?)

interface PageToken

/** Catégories de l'accueil. [id] est l'identifiant utilisé par NewPipeExtractor. */
enum class Category(val id: String) {
    /** Composé sur le téléphone, voir [PersonalFeed]. */
    FOR_YOU(""),
    PODCASTS("trending_podcasts_episodes"),
    MUSIC("trending_music"),
    GAMING("trending_gaming"),
    LIVE("live"),
    MOVIES("trending_movies_and_shows"),
}

/** De quoi afficher et retrouver une chaîne suivie. */
data class ChannelRef(val url: String, val name: String, val avatarUrl: String?)

data class Channel(val ref: ChannelRef, val subscriberCount: Long, val videos: VideoPage)

data class Subtitle(val label: String, val language: String, val url: String)

data class VideoDetails(
    val url: String,
    val title: String,
    val channel: String,
    val thumbnailUrl: String?,
    val viewCount: Long,
    val uploadedAt: String?,
    val description: String,
    val isLive: Boolean,
    /** De la meilleure à la moins bonne qualité, jamais vide. */
    val qualities: List<Quality>,
    val related: List<VideoItem>,
    val durationSeconds: Long = 0,
    /** Absente pour les rares vidéos sans page de chaîne. */
    val channelRef: ChannelRef? = null,
    val subtitles: List<Subtitle> = emptyList(),
) {
    fun toItem() = VideoItem(
        url, title, channel, thumbnailUrl, durationSeconds, viewCount, uploadedAt, isLive, channelRef?.url,
    )
}

data class Quality(val label: String, val height: Int, val source: PlayableSource)

/** Un flux et, s'il en existe un, le manifeste DASH généré qui permet de le lire par segments. */
data class Track(val url: String, val dashManifest: String? = null)

/** Où trouver l'image et le son d'une vidéo. */
sealed interface PlayableSource {
    data class Hls(val url: String) : PlayableSource

    /** [audio] vaut null quand [video] contient déjà le son. */
    data class Tracks(val video: Track, val audio: Track?) : PlayableSource

    fun toBundle(): Bundle = Bundle().apply {
        when (val source = this@PlayableSource) {
            is Hls -> putString(HLS, source.url)
            is Tracks -> {
                putString(VIDEO, source.video.url)
                putString(VIDEO_MANIFEST, source.video.dashManifest)
                putString(AUDIO, source.audio?.url)
                putString(AUDIO_MANIFEST, source.audio?.dashManifest)
            }
        }
    }

    companion object {
        private const val HLS = "hls"
        private const val VIDEO = "video"
        private const val VIDEO_MANIFEST = "video_manifest"
        private const val AUDIO = "audio"
        private const val AUDIO_MANIFEST = "audio_manifest"

        fun fromBundle(bundle: Bundle?): PlayableSource? {
            if (bundle == null) return null
            bundle.getString(HLS)?.let { return Hls(it) }
            val video = bundle.getString(VIDEO) ?: return null
            return Tracks(
                video = Track(video, bundle.getString(VIDEO_MANIFEST)),
                audio = bundle.getString(AUDIO)?.let { Track(it, bundle.getString(AUDIO_MANIFEST)) },
            )
        }
    }
}
