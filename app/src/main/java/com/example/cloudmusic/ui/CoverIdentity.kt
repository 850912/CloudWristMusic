package com.cloudwrist.music.ui

import java.util.Locale

internal data class CoverIdentity(val colorIndex: Int, val pattern: Int, val variation: Int, val glyph: String) {
    companion object {
        fun forSong(title: String, artist: String): CoverIdentity {
            val name = title.trim()
            val performer = artist.trim()
            val key = "${name.length}:$name$performer".lowercase(Locale.ROOT)
            var hash = 0xcbf29ce484222325UL.toLong()
            key.forEach { hash = (hash xor it.code.toLong()) * 0x100000001b3L }
            val seed = hash.toULong()
            val glyph = name.firstOrNull { it.isLetterOrDigit() }?.toString()?.uppercase(Locale.ROOT) ?: "?"
            return CoverIdentity((seed % 10UL).toInt(), ((seed shr 12) % 6UL).toInt(),
                ((seed shr 24) % 8UL).toInt(), glyph)
        }
    }
}
