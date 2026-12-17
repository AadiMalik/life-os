package com.lifeos.app.domain.chat

/**
 * A Firestore document holds at most 1 MiB, so a sealed chat file is stored as numbered
 * parts. Pure helpers, tested without Firebase.
 */
object MediaParts {
    const val PART_BYTES = 900_000

    fun split(bytes: ByteArray, size: Int = PART_BYTES): List<ByteArray> {
        require(size > 0)
        if (bytes.isEmpty()) return listOf(bytes)
        return (bytes.indices step size).map { bytes.copyOfRange(it, minOf(it + size, bytes.size)) }
    }

    /** Joins [parts]; null when the total does not match [size] (a part is missing or cut). */
    fun join(parts: List<ByteArray>, size: Int): ByteArray? {
        if (parts.sumOf { it.size } != size) return null
        val out = ByteArray(size)
        var at = 0
        for (p in parts) { p.copyInto(out, at); at += p.size }
        return out
    }

    /** A random id for a stored file (128 bits, hex). */
    fun newId(random: java.security.SecureRandom = java.security.SecureRandom()): String =
        ByteArray(16).also(random::nextBytes).joinToString("") { "%02x".format(it) }
}
