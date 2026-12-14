package com.cloudwrist.music.data

import java.math.BigInteger
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

internal data class WeapiEncrypted(val params: String, val encSecKey: String)

internal object NetEaseCrypto {
    private const val PRESET_KEY = "0CoJUm6Qyw8W8jud"
    private const val IV = "0102030405060708"
    private const val EAPI_KEY = "e82ckenh8dichen8"
    private const val EAPI_SEPARATOR = "-36cd479b6b5-"
    private const val RSA_EXPONENT = "010001"
    private const val RSA_MODULUS =
        "00e0b509f6259df8642dbc35662901477df22677ec152b5ff68ace615bb7b725" +
            "152b3ab17a876aea8a5aa76d2e417629ec4ee341f56135fccf695280104e0312" +
            "ecbda92557c93870114af6c9d05c4f7f0c3685b7a46bee255932575cce10b424" +
            "d813cfe4875d3e82047b97ddef52741d546b8e289dc6935b3ece0462db0a22b8e7"
    private const val ALPHABET = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"
    private val random = SecureRandom()
    private val modulus = BigInteger(RSA_MODULUS, 16)
    private val exponent = BigInteger(RSA_EXPONENT, 16)

    fun encryptWeapi(jsonPayload: String): WeapiEncrypted {
        val secretKey = CharArray(16) { ALPHABET[random.nextInt(ALPHABET.length)] }.concatToString()
        val firstPass = aesCbcEncryptBase64(jsonPayload, PRESET_KEY)
        val params = aesCbcEncryptBase64(firstPass, secretKey)
        val encSecKey = rsaEncryptHex(secretKey.reversed())
        return WeapiEncrypted(params = params, encSecKey = encSecKey)
    }

    /**
     * NetEase Cloud Music EAPI encryption:
     * digest = md5("nobody" + apiPath + "use" + jsonPayload + "md5forencrypt")
     * plain  = apiPath + "-36cd479b6b5-" + jsonPayload + "-36cd479b6b5-" + digest
     * params = UPPER_HEX(AES-128-ECB/PKCS5Padding(plain, "e82ckenh8dichen8"))
     */
    fun encryptEapi(apiPath: String, jsonPayload: String): String {
        val digest = md5Hex("nobody${apiPath}use${jsonPayload}md5forencrypt")
        val plain = "$apiPath$EAPI_SEPARATOR$jsonPayload$EAPI_SEPARATOR$digest"
        val cipher = Cipher.getInstance("AES/ECB/PKCS5Padding")
        val keySpec = SecretKeySpec(EAPI_KEY.toByteArray(Charsets.UTF_8), "AES")
        cipher.init(Cipher.ENCRYPT_MODE, keySpec)
        val encrypted = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        val hex = StringBuilder(encrypted.size * 2)
        for (byte in encrypted) {
            val v = byte.toInt() and 0xFF
            hex.append(Character.forDigit(v ushr 4, 16).uppercaseChar())
            hex.append(Character.forDigit(v and 0x0F, 16).uppercaseChar())
        }
        return hex.toString()
    }

    /**
     * Decrypts a raw binary AES-128-ECB EAPI response body (used when `e_r = "true"`, e.g. wearable gateway).
     * Falls back to UTF-8 plain text if the server returned an unencrypted JSON response.
     */
    fun decryptEapiResponse(bodyBytes: ByteArray): String {
        if (bodyBytes.isEmpty()) return ""
        val first = bodyBytes.firstOrNull { it != ' '.code.toByte() && it != '\n'.code.toByte() && it != '\r'.code.toByte() && it != '\t'.code.toByte() }
        if (first == '{'.code.toByte() || first == '['.code.toByte()) {
            return String(bodyBytes, Charsets.UTF_8)
        }
        return runCatching {
            val cipher = Cipher.getInstance("AES/ECB/PKCS5Padding")
            val keySpec = SecretKeySpec(EAPI_KEY.toByteArray(Charsets.UTF_8), "AES")
            cipher.init(Cipher.DECRYPT_MODE, keySpec)
            String(cipher.doFinal(bodyBytes), Charsets.UTF_8)
        }.getOrElse {
            String(bodyBytes, Charsets.UTF_8)
        }
    }

    private fun md5Hex(input: String): String {
        val digest = MessageDigest.getInstance("MD5").digest(input.toByteArray(Charsets.UTF_8))
        val hex = StringBuilder(digest.size * 2)
        for (byte in digest) {
            val v = byte.toInt() and 0xFF
            hex.append(Character.forDigit(v ushr 4, 16))
            hex.append(Character.forDigit(v and 0x0F, 16))
        }
        return hex.toString()
    }

    private fun aesCbcEncryptBase64(plainText: String, key: String): String {
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        val keySpec = SecretKeySpec(key.toByteArray(Charsets.UTF_8), "AES")
        val ivSpec = IvParameterSpec(IV.toByteArray(Charsets.UTF_8))
        cipher.init(Cipher.ENCRYPT_MODE, keySpec, ivSpec)
        val encrypted = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
        return Base64.getEncoder().encodeToString(encrypted)
    }

    private fun rsaEncryptHex(text: String): String {
        val value = BigInteger(1, text.toByteArray(Charsets.UTF_8))
        val encrypted = value.modPow(exponent, modulus).toString(16)
        return encrypted.padStart(256, '0')
    }
}
