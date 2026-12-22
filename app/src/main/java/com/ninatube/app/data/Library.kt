package com.ninatube.app.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import androidx.core.content.contentValuesOf
import androidx.core.database.getStringOrNull
import androidx.core.database.sqlite.transaction
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Favoris, historique et abonnements, enregistrés sur le téléphone (et dans sa sauvegarde Android).
 *
 * @param name nom du fichier ; null garde tout en mémoire, pour les tests.
 * @param dispatcher doit exécuter les écritures une par une, dans l'ordre.
 */
class Library(
    context: Context,
    name: String? = "library.db",
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO.limitedParallelism(1),
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val helper = object : SQLiteOpenHelper(context, name, null, 1) {
        override fun onCreate(db: SQLiteDatabase) {
            // Une vidéo est gardée tant qu'elle est en favori ou dans l'historique.
            db.execSQL(
                """CREATE TABLE video (
                    url TEXT PRIMARY KEY, title TEXT NOT NULL, channel TEXT NOT NULL, channel_url TEXT,
                    thumbnail TEXT, duration INTEGER NOT NULL, live INTEGER NOT NULL,
                    favorite_at INTEGER, watched_at INTEGER, position_ms INTEGER NOT NULL DEFAULT 0
                )""",
            )
            db.execSQL("CREATE TABLE subscription (url TEXT PRIMARY KEY, name TEXT NOT NULL, avatar TEXT)")
        }

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
    }

    private val scope = CoroutineScope(SupervisorJob() + dispatcher)

    private val _favorites = MutableStateFlow<List<VideoItem>>(emptyList())
    val favorites: StateFlow<List<VideoItem>> = _favorites.asStateFlow()

    private val _history = MutableStateFlow<List<VideoItem>>(emptyList())
    val history: StateFlow<List<VideoItem>> = _history.asStateFlow()

    /** Null tant que la base n'est pas lue, pour ne pas confondre avec « aucun abonnement ». */
    private val _subscriptions = MutableStateFlow<List<ChannelRef>?>(null)
    val subscriptions: StateFlow<List<ChannelRef>?> = _subscriptions.asStateFlow()

    init {
        write { }
    }

    fun setFavorite(video: VideoItem, favorite: Boolean) = write {
        if (favorite) put(video, contentValuesOf("favorite_at" to now()))
        else set(video.url, contentValuesOf("favorite_at" to null))
    }

    fun recordWatch(video: VideoItem) = write {
        put(video, contentValuesOf("watched_at" to now()))
        execSQL(
            "UPDATE video SET watched_at = NULL, position_ms = 0 WHERE watched_at IS NOT NULL AND url NOT IN " +
                "(SELECT url FROM video WHERE watched_at IS NOT NULL ORDER BY watched_at DESC LIMIT $HISTORY_LIMIT)",
        )
    }

    /** Sans effet si la vidéo n'est pas dans l'historique. */
    fun savePosition(url: String, positionMs: Long) = write {
        update("video", contentValuesOf("position_ms" to positionMs), "url = ? AND watched_at IS NOT NULL", arrayOf(url))
    }

    /** Où reprendre la vidéo ; 0 si elle est à peine commencée ou presque finie. */
    suspend fun resumePosition(url: String): Long = withContext(dispatcher) {
        helper.readableDatabase.rawQuery("SELECT position_ms, duration FROM video WHERE url = ?", arrayOf(url)).use {
            if (!it.moveToFirst()) return@use 0
            val position = it.getLong(0)
            val duration = it.getLong(1) * 1000
            if (position < 10_000 || (duration > 0 && position > duration * 95 / 100)) 0 else position
        }
    }

    fun clearHistory() = write {
        execSQL("UPDATE video SET watched_at = NULL, position_ms = 0")
    }

    fun setSubscribed(channel: ChannelRef, subscribed: Boolean) = write {
        if (subscribed) {
            val values = contentValuesOf("url" to channel.url, "name" to channel.name, "avatar" to channel.avatarUrl)
            insertWithOnConflict("subscription", null, values, SQLiteDatabase.CONFLICT_REPLACE)
        } else {
            delete("subscription", "url = ?", arrayOf(channel.url))
        }
    }

    private fun SQLiteDatabase.put(video: VideoItem, extra: ContentValues) {
        val values = contentValuesOf(
            "url" to video.url, "title" to video.title, "channel" to video.channel,
            "channel_url" to video.channelUrl, "thumbnail" to video.thumbnailUrl,
            "duration" to video.durationSeconds, "live" to if (video.isLive) 1 else 0,
        )
        values.putAll(extra)
        if (insertWithOnConflict("video", null, values, SQLiteDatabase.CONFLICT_IGNORE) == -1L) set(video.url, values)
    }

    private fun SQLiteDatabase.set(url: String, values: ContentValues) =
        update("video", values, "url = ?", arrayOf(url))

    private fun write(block: SQLiteDatabase.() -> Unit) {
        scope.launch {
            val db = helper.writableDatabase
            db.transaction {
                block()
                delete("video", "favorite_at IS NULL AND watched_at IS NULL", null)
            }
            _favorites.value = db.videos("favorite_at")
            _history.value = db.videos("watched_at")
            _subscriptions.value = db.rawQuery("SELECT url, name, avatar FROM subscription ORDER BY name COLLATE NOCASE", null)
                .use { it.map { ChannelRef(getString(0), getString(1), getStringOrNull(2)) } }
        }
    }

    /** Vidéos dont la date [column] est renseignée, la plus récente d'abord. */
    private fun SQLiteDatabase.videos(column: String): List<VideoItem> = rawQuery(
        "SELECT url, title, channel, channel_url, thumbnail, duration, live, position_ms FROM video " +
            "WHERE $column IS NOT NULL ORDER BY $column DESC",
        null,
    ).use {
        it.map {
            val duration = getLong(5)
            VideoItem(
                url = getString(0),
                title = getString(1),
                channel = getString(2),
                thumbnailUrl = getStringOrNull(4),
                durationSeconds = duration,
                viewCount = 0,
                uploadedAt = null,
                isLive = getInt(6) == 1,
                channelUrl = getStringOrNull(3),
                progress = if (duration > 0 && getLong(7) > 0) {
                    (getLong(7) / 1000f / duration).coerceAtMost(1f)
                } else null,
            )
        }
    }

    private fun <T> Cursor.map(read: Cursor.() -> T): List<T> = buildList { while (moveToNext()) add(read()) }

    private companion object {
        const val HISTORY_LIMIT = 500
    }
}
