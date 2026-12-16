package com.lifeos.app.domain

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/** Rules for the app-lock PIN. */
object PinRules {
    const val MIN = 4
    const val MAX = 6

    /** A message for the user, or null when the new PIN is fine. */
    fun problem(pin: String, confirm: String): String? = when {
        pin.length !in MIN..MAX || !pin.all(Char::isDigit) -> "Use $MIN to $MAX digits"
        pin.toSet().size == 1 -> "Too easy to guess — don't repeat one digit"
        isRun(pin) -> "Too easy to guess — avoid 1234 or 4321"
        pin != confirm -> "The two PINs don't match"
        else -> null
    }

    private fun isRun(pin: String): Boolean {
        val steps = pin.zipWithNext { a, b -> b - a }.toSet()
        return steps == setOf(1) || steps == setOf(-1)
    }
}

/** Stores the PIN as a salted PBKDF2 hash; the PIN itself is never saved. */
object PinHash {
    private const val ITERATIONS = 120_000
    private const val BITS = 256

    fun newSalt(): String = ByteArray(16).also { SecureRandom().nextBytes(it) }.let { Base64.getEncoder().encodeToString(it) }

    fun hash(pin: String, salt: String): String {
        val spec = PBEKeySpec(pin.toCharArray(), Base64.getDecoder().decode(salt), ITERATIONS, BITS)
        val bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        spec.clearPassword()
        return Base64.getEncoder().encodeToString(bytes)
    }

    fun matches(pin: String, salt: String, expectedHash: String): Boolean =
        MessageDigest.isEqual(hash(pin, salt).toByteArray(), expectedHash.toByteArray())
}

/** When the app locks, and how long to wait after wrong PINs. */
object LockRules {
    /** Coming back after this long in the background asks for the PIN again. */
    const val RELOCK_AFTER_MS = 30_000L
    const val FREE_TRIES = 5
    const val WAIT_MS = 30_000L

    fun shouldLock(enabled: Boolean, backgroundedAtMs: Long?, nowMs: Long): Boolean =
        enabled && (backgroundedAtMs == null || nowMs - backgroundedAtMs >= RELOCK_AFTER_MS)

    /** Milliseconds the user must still wait before trying again (0 = may try now). */
    fun waitRemaining(failures: Int, lastFailureAtMs: Long, nowMs: Long): Long {
        if (failures < FREE_TRIES) return 0
        val wait = WAIT_MS * (1L shl (failures - FREE_TRIES).coerceAtMost(5)) // 30s, 60s, ... up to 16 min
        return (lastFailureAtMs + wait - nowMs).coerceAtLeast(0)
    }
}
