package com.ninatube.app.ui

import android.icu.text.CompactDecimalFormat
import android.text.format.DateUtils
import com.ninatube.app.data.VideoItem
import java.util.Locale

fun formatDuration(seconds: Long): String {
    val hours = seconds / 3600
    val minutes = seconds % 3600 / 60
    return if (hours > 0) {
        "%d:%02d:%02d".format(Locale.ROOT, hours, minutes, seconds % 60)
    } else {
        "%d:%02d".format(Locale.ROOT, minutes, seconds % 60)
    }
}

fun formatViews(count: Long): String =
    CompactDecimalFormat.getInstance(Locale.FRENCH, CompactDecimalFormat.CompactStyle.SHORT).format(count) + " vues"

fun VideoItem.subtitle(): String = metadata(channel, viewCount, uploadedAt ?: publishedAt?.let(::formatAge))

fun formatAge(time: Long): String =
    DateUtils.getRelativeTimeSpanString(time, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString()

fun formatSubscribers(count: Long): String =
    CompactDecimalFormat.getInstance(Locale.FRENCH, CompactDecimalFormat.CompactStyle.SHORT).format(count) + " abonnés"

fun metadata(channel: String?, viewCount: Long, uploadedAt: String?): String = listOfNotNull(
    channel?.takeIf { it.isNotEmpty() },
    viewCount.takeIf { it > 0 }?.let(::formatViews),
    uploadedAt?.takeIf { it.isNotEmpty() },
).joinToString(" · ")
