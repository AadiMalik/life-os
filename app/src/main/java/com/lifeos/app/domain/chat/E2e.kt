package com.lifeos.app.domain.chat

import com.google.crypto.tink.subtle.AesGcmJce
import com.google.crypto.tink.subtle.Ed25519Sign
import com.google.crypto.tink.subtle.Ed25519Verify
import com.google.crypto.tink.subtle.Hkdf
import com.google.crypto.tink.subtle.X25519
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.security.GeneralSecurityException
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * End-to-end encryption for chat, following Signal's published X3DH and Double Ratchet
 * specifications, built on Google Tink's primitives (X25519, Ed25519, HKDF-SHA256, AES-256-GCM).
 * libsignal itself is AGPL-licensed, which would bind the whole app; the protocol is not.
 *
 * - Each phone has an identity (an Ed25519 signing key and an X25519 key) and publishes a signed
 *   prekey and one-time prekeys to the server (`PUT /v1/keys`).
 * - The first message to someone runs X3DH against their bundle and carries what they need to
 *   do the same ([PreKeyMessage]); after that the Double Ratchet gives every message a new key
 *   (forward secrecy) and heals after a key leak (post-compromise security).
 */
object E2eCrypto {
    private const val INFO_X3DH = "LifeOS_X3DH"
    private const val INFO_RATCHET = "LifeOS_Ratchet"
    private const val INFO_MESSAGE = "LifeOS_MessageKeys"
    const val VERSION: Byte = 1
    const val TYPE_PREKEY: Byte = 1
    const val TYPE_MESSAGE: Byte = 2
    /** How many message keys may be skipped (lost or out-of-order messages) in one chain. */
    const val MAX_SKIP = 1000

    fun dh(priv: ByteArray, pub: ByteArray): ByteArray = X25519.computeSharedSecret(priv, pub)

    fun hkdf(ikm: ByteArray, salt: ByteArray, info: String, size: Int): ByteArray =
        Hkdf.computeHkdf("HMACSHA256", ikm, salt, info.toByteArray(), size)

    fun hmac(key: ByteArray, data: ByteArray): ByteArray =
        Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(key, "HmacSHA256")) }.doFinal(data)

    /** KDF_RK: new root key and chain key from the root key and a DH output. */
    fun kdfRoot(rootKey: ByteArray, dhOut: ByteArray): Pair<ByteArray, ByteArray> {
        val out = hkdf(dhOut, rootKey, INFO_RATCHET, 64)
        return out.copyOfRange(0, 32) to out.copyOfRange(32, 64)
    }

    /** KDF_CK: next chain key and this message's key. */
    fun kdfChain(chainKey: ByteArray): Pair<ByteArray, ByteArray> =
        hmac(chainKey, byteArrayOf(2)) to hmac(chainKey, byteArrayOf(1))

    /** AES-256-GCM under a key derived from the message key; the 12-byte nonce is random and prepended. */
    fun seal(messageKey: ByteArray, plaintext: ByteArray, ad: ByteArray): ByteArray =
        AesGcmJce(hkdf(messageKey, ByteArray(32), INFO_MESSAGE, 32)).encrypt(plaintext, ad)

    fun open(messageKey: ByteArray, ciphertext: ByteArray, ad: ByteArray): ByteArray =
        AesGcmJce(hkdf(messageKey, ByteArray(32), INFO_MESSAGE, 32)).decrypt(ciphertext, ad)

    /** X3DH's shared secret from its DH outputs (F = 32 bytes of 0xFF, as in the spec). */
    fun x3dhSecret(vararg dhs: ByteArray): ByteArray {
        val ikm = ByteArrayOutputStream().apply { write(ByteArray(32) { 0xFF.toByte() }); dhs.forEach { write(it) } }.toByteArray()
        return hkdf(ikm, ByteArray(32), INFO_X3DH, 32)
    }
}

class X25519Pair(val priv: ByteArray, val pub: ByteArray) {
    companion object {
        fun generate(): X25519Pair = X25519.generatePrivateKey().let { X25519Pair(it, X25519.publicFromPrivate(it)) }
        fun fromPrivate(priv: ByteArray) = X25519Pair(priv, X25519.publicFromPrivate(priv))
    }
}

/** A phone's long-term identity. [publicKey] (64 bytes: Ed25519 then X25519) is what others see. */
class IdentityKeys(val signPriv: ByteArray, val signPub: ByteArray, val dh: X25519Pair) {
    val publicKey: ByteArray get() = signPub + dh.pub

    fun sign(data: ByteArray): ByteArray = Ed25519Sign(signPriv).sign(data)

    fun serialize(): ByteArray = signPriv + signPub + dh.priv

    companion object {
        fun generate(): IdentityKeys {
            val s = Ed25519Sign.KeyPair.newKeyPair()
            return IdentityKeys(s.privateKey, s.publicKey, X25519Pair.generate())
        }

        fun deserialize(b: ByteArray) = IdentityKeys(b.copyOfRange(0, 32), b.copyOfRange(32, 64), X25519Pair.fromPrivate(b.copyOfRange(64, 96)))

        fun signingPart(publicKey: ByteArray) = publicKey.copyOfRange(0, 32)
        fun dhPart(publicKey: ByteArray) = publicKey.copyOfRange(32, 64)

        fun verify(publicKey: ByteArray, signature: ByteArray, data: ByteArray): Boolean = try {
            Ed25519Verify(signingPart(publicKey)).verify(signature, data); true
        } catch (_: GeneralSecurityException) { false }
    }
}

/** Another user's published keys, as `GET /v1/keys/:uid` returns them. */
class PreKeyBundle(
    val registrationId: Int,
    val identityKey: ByteArray,
    val signedPreKeyId: Int,
    val signedPreKey: ByteArray,
    val signedPreKeySignature: ByteArray,
    val oneTimePreKeyId: Int?,
    val oneTimePreKey: ByteArray?,
)

class E2eException(message: String) : Exception(message)

/** Ratchet header: the sender's current ratchet key, previous chain length and message number. */
class Header(val dh: ByteArray, val pn: Int, val n: Int) {
    fun bytes(): ByteArray = ByteArrayOutputStream().also { o -> DataOutputStream(o).apply { write(dh); writeInt(pn); writeInt(n) } }.toByteArray()
}

/**
 * One conversation's Double Ratchet state. Mutated only through [encrypt] and [decrypt];
 * a message that fails to decrypt leaves it unchanged.
 */
class Session private constructor(
    var rootKey: ByteArray,
    var dhs: X25519Pair,
    var dhr: ByteArray?,
    var cks: ByteArray?,
    var ckr: ByteArray?,
    var ns: Int,
    var nr: Int,
    var pn: Int,
    /** "hex(dh):n" -> message key, oldest first. */
    val skipped: LinkedHashMap<String, ByteArray>,
    /** IK_initiator || IK_responder, bound into every message. */
    val ad: ByteArray,
    val theirIdentity: ByteArray,
    /** Set on the initiator until the first reply: every message carries the X3DH header. */
    var pendingPreKey: ByteArray?,
    /** On the responder: the initiator's ephemeral key, to recognise repeats of the same start. */
    val initEphemeral: ByteArray?,
) {
    private fun copy() = Session(
        rootKey, dhs, dhr, cks, ckr, ns, nr, pn, LinkedHashMap(skipped), ad, theirIdentity, pendingPreKey, initEphemeral,
    )

    private fun restore(s: Session) {
        rootKey = s.rootKey; dhs = s.dhs; dhr = s.dhr; cks = s.cks; ckr = s.ckr; ns = s.ns; nr = s.nr; pn = s.pn
        skipped.clear(); skipped.putAll(s.skipped); pendingPreKey = s.pendingPreKey
    }

    /** A wire message: [PreKeyMessage] until the other side has replied, then plain ratchet messages. */
    fun encrypt(plaintext: ByteArray): ByteArray {
        val chain = cks ?: throw E2eException("this side cannot send before it has received")
        val (next, mk) = E2eCrypto.kdfChain(chain)
        cks = next
        val header = Header(dhs.pub, pn, ns)
        ns++
        val ct = E2eCrypto.seal(mk, plaintext, ad + header.bytes())
        val inner = ByteArrayOutputStream().also { o -> o.write(header.bytes()); o.write(ct) }.toByteArray()
        val out = ByteArrayOutputStream()
        out.write(E2eCrypto.VERSION.toInt())
        val pre = pendingPreKey
        if (pre != null) { out.write(E2eCrypto.TYPE_PREKEY.toInt()); out.write(pre) } else out.write(E2eCrypto.TYPE_MESSAGE.toInt())
        out.write(inner)
        return out.toByteArray()
    }

    /** Decrypts the ratchet part ([inner] = header + ciphertext). */
    internal fun decryptInner(inner: ByteArray): ByteArray {
        if (inner.size < 40 + 28) throw E2eException("message too short")
        val dh = inner.copyOfRange(0, 32)
        val buf = DataInputStream(ByteArrayInputStream(inner, 32, 8))
        val header = Header(dh, buf.readInt(), buf.readInt())
        val ct = inner.copyOfRange(40, inner.size)
        val before = copy()
        try {
            val result = decryptWith(header, ct)
            pendingPreKey = null // they replied, so they have the session
            return result
        } catch (e: Exception) {
            restore(before)
            throw if (e is E2eException) e else E2eException("could not decrypt")
        }
    }

    fun decrypt(wire: ByteArray): ByteArray {
        if (wire.size < 2 || wire[0] != E2eCrypto.VERSION) throw E2eException("unknown message version")
        return when (wire[1]) {
            E2eCrypto.TYPE_MESSAGE -> decryptInner(wire.copyOfRange(2, wire.size))
            E2eCrypto.TYPE_PREKEY -> decryptInner(PreKeyMessage.parse(wire).inner)
            else -> throw E2eException("unknown message type")
        }
    }

    private fun decryptWith(h: Header, ct: ByteArray): ByteArray {
        val ad = ad + h.bytes()
        skipped.remove(key(h.dh, h.n))?.let { return E2eCrypto.open(it, ct, ad) }
        if (dhr == null || !dhr!!.contentEquals(h.dh)) {
            skip(h.pn)
            // DH ratchet step.
            pn = ns; ns = 0; nr = 0
            dhr = h.dh
            E2eCrypto.kdfRoot(rootKey, E2eCrypto.dh(dhs.priv, h.dh)).let { (rk, ck) -> rootKey = rk; ckr = ck }
            dhs = X25519Pair.generate()
            E2eCrypto.kdfRoot(rootKey, E2eCrypto.dh(dhs.priv, h.dh)).let { (rk, ck) -> rootKey = rk; cks = ck }
        }
        skip(h.n)
        val (next, mk) = E2eCrypto.kdfChain(ckr!!)
        ckr = next
        nr++
        return E2eCrypto.open(mk, ct, ad)
    }

    private fun skip(until: Int) {
        val chain = ckr ?: return
        if (until - nr > E2eCrypto.MAX_SKIP) throw E2eException("too many skipped messages")
        var ck = chain
        while (nr < until) {
            val (next, mk) = E2eCrypto.kdfChain(ck)
            skipped[key(dhr!!, nr)] = mk
            ck = next
            nr++
        }
        ckr = ck
        while (skipped.size > E2eCrypto.MAX_SKIP) skipped.remove(skipped.keys.first())
    }

    private fun key(dh: ByteArray, n: Int) = dh.joinToString("") { "%02x".format(it) } + ":" + n

    fun serialize(): ByteArray = ByteArrayOutputStream().also { o ->
        DataOutputStream(o).apply {
            writeByte(1)
            bytes(rootKey); bytes(dhs.priv); bytes(dhr); bytes(cks); bytes(ckr)
            writeInt(ns); writeInt(nr); writeInt(pn)
            writeInt(skipped.size)
            skipped.forEach { (k, v) -> writeUTF(k); bytes(v) }
            bytes(ad); bytes(theirIdentity); bytes(pendingPreKey); bytes(initEphemeral)
        }
    }.toByteArray()

    companion object {
        private fun DataOutputStream.bytes(b: ByteArray?) { if (b == null) writeInt(-1) else { writeInt(b.size); write(b) } }
        private fun DataInputStream.bytes(): ByteArray? { val n = readInt(); return if (n < 0) null else ByteArray(n).also { readFully(it) } }

        fun deserialize(b: ByteArray): Session = DataInputStream(ByteArrayInputStream(b)).run {
            require(readByte().toInt() == 1) { "unknown session format" }
            val rk = bytes()!!; val dhs = X25519Pair.fromPrivate(bytes()!!); val dhr = bytes(); val cks = bytes(); val ckr = bytes()
            val ns = readInt(); val nr = readInt(); val pn = readInt()
            val skipped = LinkedHashMap<String, ByteArray>()
            repeat(readInt()) { skipped[readUTF()] = bytes()!! }
            Session(rk, dhs, dhr, cks, ckr, ns, nr, pn, skipped, bytes()!!, bytes()!!, bytes(), bytes())
        }

        /**
         * X3DH as the initiator: checks the bundle's signature, then starts a session whose
         * messages carry the X3DH header until the other side replies.
         */
        fun initiate(me: IdentityKeys, bundle: PreKeyBundle): Session {
            if (bundle.identityKey.size != 64 || bundle.signedPreKey.size != 32) throw E2eException("bad key bundle")
            if (!IdentityKeys.verify(bundle.identityKey, bundle.signedPreKeySignature, bundle.signedPreKey)) throw E2eException("signed prekey signature does not match")
            val ek = X25519Pair.generate()
            val theirDh = IdentityKeys.dhPart(bundle.identityKey)
            val dhs = listOfNotNull(
                E2eCrypto.dh(me.dh.priv, bundle.signedPreKey),
                E2eCrypto.dh(ek.priv, theirDh),
                E2eCrypto.dh(ek.priv, bundle.signedPreKey),
                bundle.oneTimePreKey?.let { E2eCrypto.dh(ek.priv, it) },
            )
            val sk = E2eCrypto.x3dhSecret(*dhs.toTypedArray())
            val ratchet = X25519Pair.generate()
            val (rk, cks) = E2eCrypto.kdfRoot(sk, E2eCrypto.dh(ratchet.priv, bundle.signedPreKey))
            val pre = PreKeyMessage.header(me.publicKey, ek.pub, bundle.signedPreKeyId, bundle.oneTimePreKeyId ?: -1)
            return Session(rk, ratchet, bundle.signedPreKey, cks, null, 0, 0, 0, LinkedHashMap(), me.publicKey + bundle.identityKey, bundle.identityKey, pre, null)
        }

        /**
         * X3DH as the responder, from the first message. [signedPreKey] and [oneTimePreKey] are
         * this phone's private prekeys named in the message; the caller deletes the one-time key
         * once this succeeds. Returns the session and the decrypted first message.
         */
        fun respond(me: IdentityKeys, msg: PreKeyMessage, signedPreKey: X25519Pair, oneTimePreKey: X25519Pair?): Pair<Session, ByteArray> {
            if (msg.oneTimePreKeyId >= 0 && oneTimePreKey == null) throw E2eException("one-time prekey already used")
            val theirDh = IdentityKeys.dhPart(msg.identityKey)
            val dhs = listOfNotNull(
                E2eCrypto.dh(signedPreKey.priv, theirDh),
                E2eCrypto.dh(me.dh.priv, msg.ephemeral),
                E2eCrypto.dh(signedPreKey.priv, msg.ephemeral),
                oneTimePreKey?.let { E2eCrypto.dh(it.priv, msg.ephemeral) },
            )
            val sk = E2eCrypto.x3dhSecret(*dhs.toTypedArray())
            val s = Session(sk, signedPreKey, null, null, null, 0, 0, 0, LinkedHashMap(), msg.identityKey + me.publicKey, msg.identityKey, null, msg.ephemeral)
            return s to s.decryptInner(msg.inner)
        }
    }

    /** True when [msg] is a repeat of the X3DH start this session came from. */
    fun startedBy(msg: PreKeyMessage) = initEphemeral != null && initEphemeral.contentEquals(msg.ephemeral)
}

/** The first messages of a conversation: X3DH header (who I am, my ephemeral key, which prekeys) + ratchet message. */
class PreKeyMessage(val identityKey: ByteArray, val ephemeral: ByteArray, val signedPreKeyId: Int, val oneTimePreKeyId: Int, val inner: ByteArray) {
    companion object {
        private const val HEADER = 64 + 32 + 4 + 4

        fun header(identity: ByteArray, ephemeral: ByteArray, spkId: Int, opkId: Int): ByteArray =
            ByteArrayOutputStream().also { o -> DataOutputStream(o).apply { write(identity); write(ephemeral); writeInt(spkId); writeInt(opkId) } }.toByteArray()

        fun isPreKey(wire: ByteArray) = wire.size > 2 && wire[0] == E2eCrypto.VERSION && wire[1] == E2eCrypto.TYPE_PREKEY

        fun parse(wire: ByteArray): PreKeyMessage {
            if (!isPreKey(wire) || wire.size < 2 + HEADER + 40) throw E2eException("not a prekey message")
            val d = DataInputStream(ByteArrayInputStream(wire, 2 + 96, 8))
            return PreKeyMessage(wire.copyOfRange(2, 66), wire.copyOfRange(66, 98), d.readInt(), d.readInt(), wire.copyOfRange(2 + HEADER, wire.size))
        }
    }
}
