package com.cloudwrist.music.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteSourceTest {
    @Test
    fun matchesNetEasePackages() {
        assertEquals(RemoteSource.NETEASE, RemoteSource.fromPackage("com.netease.cloudmusic.watch"))
        assertEquals(RemoteSource.NETEASE, RemoteSource.fromPackage("com.netease.cloudmusic"))
        assertNull(RemoteSource.fromPackage("com.apple.android.music"))
        assertNull(RemoteSource.fromPackage("com.spotify.music"))
        assertNull(RemoteSource.fromPackage(null))
        assertTrue(RemoteSource.NETEASE.matchesPackage("com.netease.cloudmusic.watch"))
        assertFalse(RemoteSource.NETEASE.matchesPackage("com.apple.android.music"))
    }
}
