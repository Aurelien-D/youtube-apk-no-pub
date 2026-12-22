package com.ninatube.app.playback

import android.os.Bundle
import com.ninatube.app.data.PlayableSource
import com.ninatube.app.data.Segment

/**
 * Tout ce que le service de lecture doit connaître pour lire une vidéo. Transite par un [Bundle]
 * car l'interface et le service ne communiquent que par la session multimédia.
 */
data class PlaybackSpec(
    val source: PlayableSource,
    /** Fichier TTML déjà téléchargé. */
    val subtitlePath: String? = null,
    val segments: List<Segment> = emptyList(),
) {
    fun toBundle(): Bundle = source.toBundle().apply {
        putString(SUBTITLES, subtitlePath)
        putLongArray(SEGMENTS, segments.flatMap { listOf(it.startMs, it.endMs) }.toLongArray())
    }

    companion object {
        private const val SUBTITLES = "subtitles"
        private const val SEGMENTS = "segments"

        fun fromBundle(bundle: Bundle?): PlaybackSpec? {
            val source = PlayableSource.fromBundle(bundle) ?: return null
            return PlaybackSpec(
                source,
                bundle?.getString(SUBTITLES),
                bundle?.getLongArray(SEGMENTS)?.toList().orEmpty().chunked(2) { (start, end) -> Segment(start, end) },
            )
        }
    }
}
