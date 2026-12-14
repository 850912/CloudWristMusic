package com.cloudwrist.music.data

internal object LyricsIdentity {
    fun key(title: String, artist: String, album: String, duration: Long, id: Long?): String {
        val identity = if (id != null && id > 0) "cloud:$id"
        else recordingIdentity(title, artist, album, duration)
        return sha256(identity)
    }

    fun recordingKey(title: String, artist: String, album: String, duration: Long): String =
        sha256(recordingIdentity(title, artist, album, duration))

    fun titleArtistKey(title: String, artist: String): String? {
        val nt = SongInfoMatch.normalize(title)
        val na = SongInfoMatch.normalize(artist)
        if (nt.isBlank()) return null
        return sha256("ta|$nt|$na")
    }

    fun lookupKeys(title: String, artist: String, album: String, duration: Long, id: Long?): List<String> {
        val keys = LinkedHashSet<String>(3)
        keys += key(title, artist, album, duration, id)
        keys += recordingKey(title, artist, album, duration)
        titleArtistKey(title, artist)?.let { keys += it }
        return keys.toList()
    }

    private fun recordingIdentity(title: String, artist: String, album: String, duration: Long): String =
        listOf(
            "recording",
            SongInfoMatch.normalize(title),
            SongInfoMatch.normalize(artist),
            SongInfoMatch.normalize(album),
            (duration / 1000).toString(),
        ).joinToString("|")

    private fun sha256(raw: String): String =
        java.security.MessageDigest.getInstance("SHA-256")
            .digest(raw.toByteArray(Charsets.UTF_8))
            .toHexString()
}
