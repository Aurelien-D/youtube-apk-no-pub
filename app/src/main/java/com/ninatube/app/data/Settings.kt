package com.ninatube.app.data

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class SettingsState(
    val skip: Set<SegmentCategory> = setOf(SegmentCategory.SPONSOR),
    val keepHistory: Boolean = true,
    val hideShorts: Boolean = true,
    /** Langue des sous-titres choisie la dernière fois, reprise d'une vidéo à l'autre ; null = désactivés. */
    val subtitleLanguage: String? = null,
)

class Settings(context: Context) {
    private val preferences = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(read())
    val state: StateFlow<SettingsState> = _state.asStateFlow()

    fun setSkip(category: SegmentCategory, enabled: Boolean) =
        update { it.copy(skip = if (enabled) it.skip + category else it.skip - category) }

    fun setKeepHistory(enabled: Boolean) = update { it.copy(keepHistory = enabled) }

    fun setHideShorts(enabled: Boolean) = update { it.copy(hideShorts = enabled) }

    fun setSubtitleLanguage(language: String?) = update { it.copy(subtitleLanguage = language) }

    private fun update(change: (SettingsState) -> SettingsState) {
        val state = change(_state.value)
        _state.value = state
        preferences.edit {
            putStringSet(SKIP, state.skip.map { it.id }.toSet())
            putBoolean(HISTORY, state.keepHistory)
            putBoolean(HIDE_SHORTS, state.hideShorts)
            putString(SUBTITLES, state.subtitleLanguage)
        }
    }

    private fun read(): SettingsState {
        val default = SettingsState()
        val ids = preferences.getStringSet(SKIP, null)
        return SettingsState(
            skip = ids?.let { saved -> SegmentCategory.entries.filter { it.id in saved }.toSet() } ?: default.skip,
            keepHistory = preferences.getBoolean(HISTORY, default.keepHistory),
            hideShorts = preferences.getBoolean(HIDE_SHORTS, default.hideShorts),
            subtitleLanguage = preferences.getString(SUBTITLES, null),
        )
    }

    private companion object {
        const val SKIP = "skip"
        const val HISTORY = "history"
        const val HIDE_SHORTS = "hide_shorts"
        const val SUBTITLES = "subtitles"
    }
}
