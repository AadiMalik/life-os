package com.lifeos.app.domain.chat

import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Chat files (photos, voice notes, videos, documents) are sealed with a fresh AES-256-GCM key
 * each before upload. The server only stores the sealed bytes; the key travels inside the
 * end-to-end encrypted message. Layout: 12-byte nonce + ciphertext + 16-byte tag.
 */
object MediaCrypto {
    private const val NONCE = 12
    private val random = SecureRandom()

    class Sealed(val bytes: ByteArray, val key: ByteArray)

    fun seal(plain: ByteArray): Sealed {
        val key = ByteArray(32).also(random::nextBytes)
        val nonce = ByteArray(NONCE).also(random::nextBytes)
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce)) }
        return Sealed(nonce + c.doFinal(plain), key)
    }

    /** Throws when the bytes were changed or the key is wrong. */
    fun open(sealed: ByteArray, key: ByteArray): ByteArray {
        if (sealed.size < NONCE + 16 || key.size != 32) throw E2eException("bad file")
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, sealed, 0, NONCE)) }
        return try { c.doFinal(sealed, NONCE, sealed.size - NONCE) } catch (e: Exception) { throw E2eException("file does not open") }
    }
}

/** Kind of file in a chat message. */
enum class MediaType { Photo, Video, Voice, File;
    companion object { fun fromName(n: String?) = entries.firstOrNull { it.name == n } }
}
