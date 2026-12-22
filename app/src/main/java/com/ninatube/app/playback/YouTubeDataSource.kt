package com.ninatube.app.playback

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper

/**
 * Requêtes vers les serveurs vidéo de YouTube. Ils attendent la même forme que celle de leurs
 * propres applications : plage d'octets dans l'adresse (et non dans l'en-tête `Range`), requête
 * POST et agent utilisateur du client pour lequel les adresses ont été générées. Sans cela le
 * débit est bridé, ou la requête refusée.
 */
@OptIn(UnstableApi::class)
object YouTubeDataSource {
    private val postBody = byteArrayOf(0x78, 0)

    private fun http(): DefaultHttpDataSource.Factory = DefaultHttpDataSource.Factory()
        .setUserAgent(YoutubeParsingHelper.getVisionOsUserAgent(null))
        .setKeepPostFor302Redirects(true)
        .setConnectTimeoutMs(15_000)
        .setReadTimeoutMs(15_000)

    /** Pour les directs, dont les listes de lecture se demandent normalement. */
    fun hlsFactory(): DataSource.Factory = http()

    fun factory(): DataSource.Factory = ResolvingDataSource.Factory(http(), ::resolve)

    fun resolve(spec: DataSpec): DataSpec {
        if (spec.uri.path?.startsWith("/videoplayback") != true) return spec
        val end = if (spec.length == C.LENGTH_UNSET.toLong()) "" else "${spec.position + spec.length - 1}"
        return spec.buildUpon()
            .setUri(Uri.parse("${spec.uri}&range=${spec.position}-$end"))
            .setHttpMethod(DataSpec.HTTP_METHOD_POST)
            .setHttpBody(postBody)
            // La réponse ne contient que la plage demandée : elle se lit depuis son début.
            .setPosition(0)
            .setLength(C.LENGTH_UNSET.toLong())
            .build()
    }
}
