package com.ninatube.app.data

import java.net.URI
import java.net.URISyntaxException

/** Reconnaît un lien de vidéo YouTube dans un texte partagé, collé ou reçu d'une autre application. */
object YouTubeLinks {
    private val urlPattern = Regex("""(?<![\w-])(?:https?://)?(?:[\w-]+\.)?(?:youtube\.com|youtu\.be|youtube-nocookie\.com)/\S+""", RegexOption.IGNORE_CASE)
    private val idPattern = Regex("[A-Za-z0-9_-]{11}")
    private val pathPrefixes = setOf("shorts", "live", "embed", "v")

    /** L'adresse canonique de la première vidéo trouvée, ou null. */
    fun findVideo(text: String?): String? =
        videoIdOf(text)?.let(::urlOf)

    fun urlOf(id: String): String = "https://www.youtube.com/watch?v=$id"

    /** L'identifiant de la première vidéo trouvée, ou null. */
    fun videoIdOf(text: String?): String? =
        text?.let { urlPattern.findAll(it).firstNotNullOfOrNull { match -> videoId(match.value) } }

    /** Vrai si le texte contient une adresse YouTube, même si ce n'est pas une vidéo. */
    fun isYouTubeLink(text: String): Boolean = urlPattern.containsMatchIn(text)

    private fun videoId(link: String): String? {
        val uri = try {
            URI(if (link.startsWith("http", ignoreCase = true)) link else "https://$link")
        } catch (_: URISyntaxException) {
            return null
        }
        val segments = uri.path.orEmpty().split('/').filter { it.isNotEmpty() }
        val candidate = when {
            uri.host.equals("youtu.be", ignoreCase = true) -> segments.firstOrNull()
            segments.firstOrNull() == "watch" ->
                uri.query.orEmpty().split('&').firstOrNull { it.startsWith("v=") }?.removePrefix("v=")
            segments.firstOrNull() in pathPrefixes -> segments.getOrNull(1)
            else -> null
        }
        return candidate?.let { idPattern.find(it)?.value }
    }
}
