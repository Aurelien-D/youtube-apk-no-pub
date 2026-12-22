package com.ninatube.app.data

import java.io.File

interface VideoRepository {
    suspend fun category(category: Category): VideoPage
    suspend fun search(query: String): VideoPage
    suspend fun more(token: PageToken): VideoPage
    suspend fun suggestions(query: String): List<String>
    suspend fun details(url: String): VideoDetails
    suspend fun channel(url: String): Channel

    /** Dernières vidéos d'une chaîne, avec leur date exacte. */
    suspend fun latest(channel: ChannelRef): List<VideoItem>

    /** Télécharge les sous-titres, au format TTML. */
    suspend fun subtitleFile(subtitle: Subtitle): File
}

/** Aucun flux lisible n'a été trouvé pour la vidéo. */
class NoPlayableStreamException : Exception()
