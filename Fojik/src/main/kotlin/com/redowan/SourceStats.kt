package com.redowan

import android.content.Context
import android.content.SharedPreferences

/**
 * Local per-source usage tracker + speed classifier (ported from the Mlsbd
 * plugin — repo-best pattern). Every server that successfully yields a
 * playable link bumps a persistent view counter (SharedPreferences, survives
 * restarts) and each emitted label carries a speed class derived from the
 * final host, e.g. "Fojik GDS 1080p [Fast | 4 views]".
 */
object SourceStats {

    private const val PREFS = "FojikSourceStatsPrefs"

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

    /**
     * Speed class by final host:
     *  Fast = signed direct files (googleusercontent, r2.cloudflarestorage)
     *  Med  = resolver file hosts (gofile, mega, 1fichier, transfer.it…)
     */
    fun speed(host: String): String {
        val h = host.lowercase()
        return when {
            listOf(
                "googleusercontent", "r2.cloudflarestorage", "r2.dev",
                "cdn-hub", "gdrive", "storage.googleapis",
            ).any { it in h } -> "Fast"
            listOf(
                "gofile", "mega.nz", "1fichier", "mediafire", "transfer.it",
                "pixeldrain", "boabd", "mega",
            ).any { it in h } -> "Med"
            else -> ""
        }
    }

    /**
     * Append speed + usage info to a source label:
     * "Fojik GDS 1080p" -> "Fojik GDS 1080p [Fast | 4 views]".
     */
    fun decorate(host: String, baseLabel: String): String {
        val s = speed(host)
        val v = views(host)
        val parts = mutableListOf<String>()
        if (s.isNotEmpty()) parts.add(s)
        if (v > 0) parts.add("$v views")
        if (parts.isEmpty()) return baseLabel
        return "$baseLabel [${parts.joinToString(" | ")}]"
    }

    /**
     * Normalise a final URL into a stable host key for counters/speed.
     */
    fun hostKeyOf(link: String): String {
        val l = link.lowercase()
        return when {
            "googleusercontent" in l -> "gdrive direct"
            "storage.googleapis" in l -> "gdrive direct"
            "r2.cloudflarestorage" in l || "r2.dev" in l -> "r2 direct"
            "cdn-hub" in l -> "cdn-hub"
            "gofile" in l -> "gofile"
            "mega.nz" in l -> "mega"
            "1fichier" in l -> "1fichier"
            "mediafire" in l -> "mediafire"
            "transfer.it" in l -> "transfer.it"
            "boabd" in l -> "boabd r2"
            else -> link.substringBefore("/").substringAfter("//").take(24)
        }
    }
}
