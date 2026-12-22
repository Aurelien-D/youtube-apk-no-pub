package com.ninatube.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONException
import java.io.IOException
import java.security.MessageDigest

/** Types de passages que l'on peut sauter. [id] est leur nom dans SponsorBlock. */
enum class SegmentCategory(val id: String) {
    SPONSOR("sponsor"),
    SELF_PROMOTION("selfpromo"),
    REMINDER("interaction"),
    INTRO("intro"),
    OUTRO("outro"),
}

data class Segment(val startMs: Long, val endMs: Long)

fun interface SegmentSource {
    /** Passages à sauter dans la vidéo ; vide si aucun n'est connu ou si le service ne répond pas. */
    suspend fun segments(videoUrl: String, categories: Set<SegmentCategory>): List<Segment>
}

/**
 * Base collaborative [SponsorBlock](https://sponsor.ajay.app). On n'envoie que les quatre premiers
 * caractères de l'empreinte de la vidéo : le service répond pour toutes celles qui les partagent,
 * et ne sait donc pas laquelle est regardée.
 */
class SponsorBlock(private val client: OkHttpClient) : SegmentSource {

    override suspend fun segments(videoUrl: String, categories: Set<SegmentCategory>): List<Segment> {
        val id = YouTubeLinks.videoIdOf(videoUrl)
        if (id == null || categories.isEmpty()) return emptyList()
        // La lecture attend cette réponse : mieux vaut un sponsor non sauté qu'une vidéo qui tarde.
        return withTimeoutOrNull(3_000) {
            runInterruptible(Dispatchers.IO) { request(id, categories) }
        }.orEmpty()
    }

    private fun request(id: String, categories: Set<SegmentCategory>): List<Segment> {
        val url = "https://sponsor.ajay.app/api/skipSegments".toHttpUrl().newBuilder()
            .addPathSegment(hashPrefix(id))
            .addQueryParameter("categories", JSONArray(categories.map { it.id }).toString())
            .addQueryParameter("actionTypes", """["skip"]""")
            .build()
        return try {
            client.newCall(Request.Builder().url(url).build()).execute().use {
                if (it.isSuccessful) parse(it.body.string(), id) else emptyList()
            }
        } catch (_: IOException) {
            emptyList()
        } catch (_: JSONException) {
            emptyList()
        }
    }

    companion object {
        fun hashPrefix(id: String): String =
            MessageDigest.getInstance("SHA-256").digest(id.toByteArray()).take(2).joinToString("") { "%02x".format(it) }

        fun parse(json: String, id: String): List<Segment> {
            val videos = JSONArray(json)
            val video = (0 until videos.length()).map(videos::getJSONObject).firstOrNull { it.getString("videoID") == id }
                ?: return emptyList()
            val segments = video.getJSONArray("segments")
            return merge((0 until segments.length()).map {
                val bounds = segments.getJSONObject(it).getJSONArray("segment")
                Segment((bounds.getDouble(0) * 1000).toLong(), (bounds.getDouble(1) * 1000).toLong())
            })
        }

        /** Réunit les passages qui se touchent, pour ne faire qu'un seul saut, et ignore les infimes. */
        fun merge(segments: List<Segment>): List<Segment> =
            segments.sortedBy { it.startMs }.fold(emptyList<Segment>()) { merged, next ->
                val last = merged.lastOrNull()
                if (last != null && next.startMs <= last.endMs + 500) {
                    merged.dropLast(1) + last.copy(endMs = maxOf(last.endMs, next.endMs))
                } else {
                    merged + next
                }
            }.filter { it.endMs - it.startMs >= 1_000 }
    }
}
