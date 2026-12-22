package com.ninatube.app.data

interface VideoRepository {
    suspend fun category(category: Category): VideoPage
    suspend fun search(query: String): VideoPage
    suspend fun more(token: PageToken): VideoPage
    suspend fun suggestions(query: String): List<String>
    suspend fun details(url: String): VideoDetails
}

/** Aucun flux lisible n'a été trouvé pour la vidéo. */
class NoPlayableStreamException : Exception()
