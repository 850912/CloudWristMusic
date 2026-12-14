package com.cloudwrist.music.data

import org.junit.Assert.assertEquals
import org.junit.Test

class NetEaseSmsLoginTest {
    @Test
    fun normalizesPhoneAndCountryCode() {
        assertEquals("13800138000", NetEaseDirectRepository.normalizePhoneNumber("138-0013 8000"))
        assertEquals("86", NetEaseDirectRepository.normalizeCountryCode("+86"))
        assertEquals("86", NetEaseDirectRepository.normalizeCountryCode(""))
        assertEquals("852", NetEaseDirectRepository.normalizeCountryCode("+852"))
    }

    @Test
    fun extractsAuthCookiesFromHeadersAndBodyCookieString() {
        val fromHeaders = NetEaseDirectRepository.extractAuthCookies(
            setCookieHeaders = listOf(
                "MUSIC_U=token_header_123; Path=/; HttpOnly",
                "__csrf=csrf_abc; Path=/",
            ),
            bodyCookie = "",
        )
        assertEquals("token_header_123", fromHeaders["MUSIC_U"])
        assertEquals("csrf_abc", fromHeaders["__csrf"])

        val fromBody = NetEaseDirectRepository.extractAuthCookies(
            setCookieHeaders = emptyList(),
            bodyCookie = "NMTID=xxx; MUSIC_U=token_body_999; __csrf=csrf_xyz; Path=/",
        )
        assertEquals("token_body_999", fromBody["MUSIC_U"])
        assertEquals("csrf_xyz", fromBody["__csrf"])
    }
}
