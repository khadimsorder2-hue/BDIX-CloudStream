package com.redowan

import android.content.Context
import android.content.SharedPreferences

/**
 * Local per-source usage tracker + speed classifier (same pattern as the
 * Mlsbd / MovieLinkBD plugins). Every server that successfully yields a
 * playable link bumps a persistent view counter (SharedPreferences,
 * survives restarts) and each emitted label carries a speed class:
 * "MmsVibeX - Original [Fast | 4 views]".
 */
object SourceStats {

    private const val PREFS = "MmsVibexSourceStatsPrefs"

    @Volatile
    private var prefs: SharedPreferences? = null

    fun init(context: Context) {
        if (prefs == null) {
            prefs = context.applicationContext.getSharedPreferences(PREFS, 0)
        }
    }

    private fun p(): SharedPreferences? = prefs

    /** Bump the view counter for a host key. */
    fun record(host: String) {
        val key = host.lowercase().trim()
        if (key.isEmpty()) return
        val pref = p() ?: return
        pref.edit().putInt(key, (pref.getInt(key, 0) + 1)).apply()
    }

    fun views(host: String): Int {
        return p()?.getInt(host.lowercase().trim(), 0) ?: 0
    }

    /** Speed class by final host — direct CDN mp4 streams fast on BD networks. */
    fun speed(host: String): String {
        val h = host.lowercase()
        return when {
            listOf("cdn.mmsvibex", "processed", "cdnupload").any { it in h } -> "Fast"
            else -> ""
        }
    }

    /** Append speed + usage info to a source label. */
    fun decorate(host: String, baseLabel: String): String {
        val s = speed(host)
        val v = views(host)
        val parts = mutableListOf<String>()
        if (s.isNotEmpty()) parts.add(s)
        if (v > 0) parts.add("$v views")
        if (parts.isEmpty()) return baseLabel
        return "$baseLabel [${parts.joinToString(" | ")}]"
    }

    /** Stable host key for counters/speed. */
    fun hostKeyOf(link: String): String {
        val l = link.lowercase()
        return when {
            "cdn.mmsvibex" in l -> "mmsvibex cdn"
            else -> link.substringBefore("/").substringAfter("//").take(24)
        }
    }
}
