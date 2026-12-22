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
import kotlinx.coroutines.flow.update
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
        trimHistory()
    }

    private fun SQLiteDatabase.trimHistory() = execSQL(
        "UPDATE video SET watched_at = NULL, position_ms = 0 WHERE watched_at IS NOT NULL AND url NOT IN " +
            "(SELECT url FROM video WHERE watched_at IS NOT NULL ORDER BY watched_at DESC LIMIT $HISTORY_LIMIT)",
    )

    /**
     * Sans effet si la vidéo n'est pas dans l'historique. Appelé toutes les dix secondes : ne corrige
     * que la vidéo concernée au lieu de relire toute la base.
     */
    fun savePosition(url: String, positionMs: Long) {
        scope.launch {
            val values = contentValuesOf("position_ms" to positionMs)
            val db = helper.writableDatabase
            if (db.update("video", values, "url = ? AND watched_at IS NOT NULL", arrayOf(url)) == 0) return@launch
            fun List<VideoItem>.corrected() =
                map { if (it.url == url) it.copy(progress = progress(positionMs, it.durationSeconds)) else it }
            _favorites.update { it.corrected() }
            _history.update { it.corrected() }
        }
    }

    /** Ajoute un export YouTube sans rien effacer de ce qui est déjà enregistré ici. */
    suspend fun import(data: TakeoutData) = withContext(dispatcher) {
        val db = helper.writableDatabase
        // Sans date exacte, les vidéos importées se rangent dans l'ordre, avant celles vues ici.
        val oldest = db.rawQuery("SELECT MIN(watched_at) FROM video", null).use {
            if (it.moveToFirst() && !it.isNull(0)) it.getLong(0) else now()
        }
        db.transaction {
            data.history.distinctBy { it.video.url }.take(HISTORY_LIMIT).forEachIndexed { index, watched ->
                val at = watched.watchedAt ?: (oldest - (index + 1) * 1000L)
                val values = values(watched.video).apply { put("watched_at", at) }
                if (insertWithOnConflict("video", null, values, SQLiteDatabase.CONFLICT_IGNORE) == -1L) {
                    execSQL("UPDATE video SET watched_at = MAX(COALESCE(watched_at, 0), ?) WHERE url = ?", arrayOf<Any>(at, watched.video.url))
                }
            }
            data.subscriptions.forEach {
                insertWithOnConflict("subscription", null, values(it), SQLiteDatabase.CONFLICT_IGNORE)
            }
            trimHistory()
        }
        publish(db)
    }

    /** Complète le nom et l'image d'une chaîne suivie : un export YouTube ne contient pas les images. */
    fun updateChannel(channel: ChannelRef) {
        if (_subscriptions.value.orEmpty().any { it.url == channel.url && it != channel }) {
            write { update("subscription", values(channel), "url = ?", arrayOf(channel.url)) }
        }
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
            insertWithOnConflict("subscription", null, values(channel), SQLiteDatabase.CONFLICT_REPLACE)
        } else {
            delete("subscription", "url = ?", arrayOf(channel.url))
        }
    }

    private fun SQLiteDatabase.put(video: VideoItem, extra: ContentValues) {
        val values = values(video).apply { putAll(extra) }
        if (insertWithOnConflict("video", null, values, SQLiteDatabase.CONFLICT_IGNORE) == -1L) set(video.url, values)
    }

    private fun values(channel: ChannelRef) =
        contentValuesOf("url" to channel.url, "name" to channel.name, "avatar" to channel.avatarUrl)

    private fun values(video: VideoItem) = contentValuesOf(
        "url" to video.url, "title" to video.title, "channel" to video.channel,
        "channel_url" to video.channelUrl, "thumbnail" to video.thumbnailUrl,
        "duration" to video.durationSeconds, "live" to if (video.isLive) 1 else 0,
    )

    private fun SQLiteDatabase.set(url: String, values: ContentValues) =
        update("video", values, "url = ?", arrayOf(url))

    private fun write(block: SQLiteDatabase.() -> Unit) {
        scope.launch {
            val db = helper.writableDatabase
            db.transaction {
                block()
                delete("video", "favorite_at IS NULL AND watched_at IS NULL", null)
            }
            publish(db)
        }
    }

    private fun publish(db: SQLiteDatabase) {
        _favorites.value = db.videos("favorite_at")
        _history.value = db.videos("watched_at")
        // En dernier : sa première valeur annonce que toute la bibliothèque est lue.
        _subscriptions.value = db.rawQuery("SELECT url, name, avatar FROM subscription ORDER BY name COLLATE NOCASE", null)
            .use { it.map { ChannelRef(getString(0), getString(1), getStringOrNull(2)) } }
    }

    private fun progress(positionMs: Long, durationSeconds: Long): Float? =
        if (durationSeconds > 0 && positionMs > 0) (positionMs / 1000f / durationSeconds).coerceAtMost(1f) else null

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
                progress = progress(getLong(7), duration),
            )
        }
    }

    private fun <T> Cursor.map(read: Cursor.() -> T): List<T> = buildList { while (moveToNext()) add(read()) }

    private companion object {
        const val HISTORY_LIMIT = 5000
    }
}
