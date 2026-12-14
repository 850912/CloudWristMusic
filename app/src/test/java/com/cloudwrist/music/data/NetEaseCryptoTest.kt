package com.cloudwrist.music.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NetEaseCryptoTest {
    @Test
    fun encryptWeapiProducesValidHexSecKeyAndDistinctSalts() {
        val first = NetEaseCrypto.encryptWeapi("""{"type":1,"csrf_token":""}""")
        val second = NetEaseCrypto.encryptWeapi("""{"type":1,"csrf_token":""}""")
        assertEquals(256, first.encSecKey.length)
        assertTrue(first.encSecKey.matches(Regex("[0-9a-f]{256}")))
        assertTrue(first.params.isNotBlank())
        assertNotEquals(first.encSecKey, second.encSecKey)
        assertNotEquals(first.params, second.params)
    }

    @Test
    fun encryptEapiProducesDeterministicUppercaseHexBlocks() {
        val hex = NetEaseCrypto.encryptEapi("/api/content/activity/listen/data/total", "{}")
        assertTrue(hex.isNotBlank())
        assertEquals(0, hex.length % 32)
        assertTrue(hex.matches(Regex("[0-9A-F]+")))
        assertEquals(hex, NetEaseCrypto.encryptEapi("/api/content/activity/listen/data/total", "{}"))
    }

    @Test
    fun decryptEapiResponse_roundTripsBinaryAesAndPlainJson() {
        val sampleJson = """{"code":200,"unikey":"abc-123"}"""
        val cipher = javax.crypto.Cipher.getInstance("AES/ECB/PKCS5Padding")
        val keySpec = javax.crypto.spec.SecretKeySpec("e82ckenh8dichen8".toByteArray(Charsets.UTF_8), "AES")
        cipher.init(javax.crypto.Cipher.ENCRYPT_MODE, keySpec)
        val encrypted = cipher.doFinal(sampleJson.toByteArray(Charsets.UTF_8))

        assertEquals(sampleJson, NetEaseCrypto.decryptEapiResponse(encrypted))
        assertEquals(sampleJson, NetEaseCrypto.decryptEapiResponse(sampleJson.toByteArray(Charsets.UTF_8)))
    }
}
