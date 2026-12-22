package com.ninatube.app.data

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.util.Log
import androidx.core.content.IntentCompat
import com.ninatube.app.BuildConfig
import com.ninatube.app.NinaTubeApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException

data class Release(val version: String, val apkUrl: String, val size: Long)

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Available(val release: Release) : UpdateState
    /** [progress] va de 0 à 1. */
    data class Downloading(val release: Release, val progress: Float) : UpdateState
    data class Installing(val release: Release) : UpdateState
    /** [release] est null quand c'est la recherche qui a échoué. */
    data class Failed(val release: Release?) : UpdateState
}

/**
 * Met l'application à jour depuis les versions publiées sur GitHub. Android refuse de lui-même un APK
 * qui ne porte pas la même signature, et conserve toutes les données.
 */
class Updater(private val context: Context, private val client: OkHttpClient) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val preferences = context.getSharedPreferences("updates", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()
    private var job: Job? = null

    /** Recherche discrète, au plus deux fois par jour. */
    fun checkInBackground() {
        val now = System.currentTimeMillis()
        if (now - preferences.getLong(LAST_CHECK, 0) < CHECK_INTERVAL_MS) return
        start {
            val state = check()
            _state.value = if (state is UpdateState.Available) state else UpdateState.Idle
        }
    }

    fun check(): UpdateState {
        _state.value = UpdateState.Checking
        return try {
            client.newCall(Request.Builder().url(BuildConfig.UPDATE_URL).build()).execute().use {
                if (!it.isSuccessful) throw IOException("Réponse ${it.code}")
                preferences.edit().putLong(LAST_CHECK, System.currentTimeMillis()).apply()
                val release = parse(it.body.string())
                if (release != null && isNewer(release.version, BuildConfig.VERSION_NAME)) {
                    UpdateState.Available(release)
                } else {
                    UpdateState.UpToDate
                }
            }
        } catch (e: IOException) {
            Log.w("NinaTube", "Recherche de mise à jour en échec", e)
            UpdateState.Failed(null)
        } catch (e: JSONException) {
            Log.w("NinaTube", "Réponse inattendue", e)
            UpdateState.Failed(null)
        }
    }

    fun checkNow() = start { _state.value = check() }

    fun install(release: Release) = start {
        try {
            download(release)
        } catch (e: IOException) {
            Log.w("NinaTube", "Téléchargement en échec", e)
            _state.value = UpdateState.Failed(release)
        }
    }

    private fun start(block: () -> Unit) {
        if (job?.isActive == true) return
        job = scope.launch { block() }
    }

    /** Écrit l'APK directement dans l'installateur d'Android. */
    private fun download(release: Release) {
        _state.value = UpdateState.Downloading(release, 0f)
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                // Après une première mise à jour acceptée, les suivantes se passent de confirmation.
                setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
        }
        val id = installer.createSession(params)
        try {
            installer.openSession(id).use { session ->
                client.newCall(Request.Builder().url(release.apkUrl).build()).execute().use { response ->
                    if (!response.isSuccessful) throw IOException("Réponse ${response.code}")
                    session.openWrite("NinaTube.apk", 0, -1).use { output ->
                        val total = response.body.contentLength().takeIf { it > 0 } ?: release.size
                        val input = response.body.byteStream()
                        val buffer = ByteArray(64 * 1024)
                        var written = 0L
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            output.write(buffer, 0, count)
                            written += count
                            if (total > 0) {
                                _state.value = UpdateState.Downloading(release, (written.toFloat() / total).coerceAtMost(1f))
                            }
                        }
                        session.fsync(output)
                    }
                }
                _state.value = UpdateState.Installing(release)
                val result = PendingIntent.getBroadcast(
                    context, id, Intent(context, InstallResultReceiver::class.java),
                    // Modifiable : Android y ajoute le résultat.
                    PendingIntent.FLAG_UPDATE_CURRENT or
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0,
                )
                session.commit(result.intentSender)
            }
        } catch (e: IOException) {
            installer.abandonSession(id)
            throw e
        }
    }

    internal fun onInstallFailed(cancelled: Boolean) {
        val release = (_state.value as? UpdateState.Installing)?.release
        _state.value = if (cancelled && release != null) UpdateState.Available(release) else UpdateState.Failed(release)
    }

    companion object {
        private const val LAST_CHECK = "last_check"
        private const val CHECK_INTERVAL_MS = 12 * 3_600_000L

        /** Null si la version n'a pas d'APK. */
        fun parse(json: String): Release? {
            val release = JSONObject(json)
            val assets = release.getJSONArray("assets")
            val apk = (0 until assets.length()).map(assets::getJSONObject)
                .firstOrNull { it.getString("name").endsWith(".apk") } ?: return null
            return Release(
                release.getString("tag_name").removePrefix("v"),
                apk.getString("browser_download_url"),
                apk.optLong("size"),
            )
        }

        fun isNewer(candidate: String, current: String): Boolean {
            val (new, old) = listOf(candidate, current).map { version -> version.split('.').map { it.toIntOrNull() ?: 0 } }
            for (i in 0 until maxOf(new.size, old.size)) {
                val difference = new.getOrElse(i) { 0 } - old.getOrElse(i) { 0 }
                if (difference != 0) return difference > 0
            }
            return false
        }
    }
}

/** Reçoit la réponse de l'installateur. En cas de succès, Android a déjà remplacé et arrêté l'application. */
class InstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val updater = (context.applicationContext as NinaTubeApp).updater
        when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION ->
                IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
                    ?.let { context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            PackageInstaller.STATUS_SUCCESS -> Unit
            else -> {
                Log.w("NinaTube", "Installation refusée : ${intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)}")
                updater.onInstallFailed(cancelled = status == PackageInstaller.STATUS_FAILURE_ABORTED)
            }
        }
    }
}
