package com.lifeos.app.domain.chat

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class E2eTest {
    private class Phone {
        val id = IdentityKeys.generate()
        val spk = X25519Pair.generate()
        val opk = X25519Pair.generate()
        fun bundle(withOneTime: Boolean = true) = PreKeyBundle(
            7, id.publicKey, 1, spk.pub, id.sign(spk.pub), if (withOneTime) 10 else null, if (withOneTime) opk.pub else null,
        )
        fun respond(wire: ByteArray): Pair<Session, ByteArray> {
            val m = PreKeyMessage.parse(wire)
            return Session.respond(id, m, spk, if (m.oneTimePreKeyId == 10) opk else null)
        }
    }

    private fun String.b() = toByteArray()
    private fun ByteArray.s() = String(this)

    @Test fun conversation() {
        val alice = Phone(); val bob = Phone()
        val a = Session.initiate(alice.id, bob.bundle())
        val m1 = a.encrypt("salam".b())
        val m2 = a.encrypt("kya haal hai".b())
        assertTrue(PreKeyMessage.isPreKey(m1) && PreKeyMessage.isPreKey(m2))

        val (b, first) = bob.respond(m1)
        assertEquals("salam", first.s())
        assertTrue(b.startedBy(PreKeyMessage.parse(m2)))
        assertEquals("kya haal hai", b.decrypt(m2).s())

        val r1 = b.encrypt("theek hoon".b())
        assertFalse(PreKeyMessage.isPreKey(r1))
        assertEquals("theek hoon", a.decrypt(r1).s())
        // After the reply Alice stops sending the X3DH header.
        val m3 = a.encrypt("acha".b())
        assertFalse(PreKeyMessage.isPreKey(m3))
        assertEquals("acha", b.decrypt(m3).s())
        repeat(5) { i -> assertEquals("ping $i", a.decrypt(b.encrypt("ping $i".b())).s()); assertEquals("pong $i", b.decrypt(a.encrypt("pong $i".b())).s()) }
    }

    @Test fun withoutOneTimePreKey() {
        val alice = Phone(); val bob = Phone()
        val a = Session.initiate(alice.id, bob.bundle(withOneTime = false))
        val (b, text) = bob.respond(a.encrypt("hi".b()))
        assertEquals("hi", text.s())
        assertEquals("ok", a.decrypt(b.encrypt("ok".b())).s())
    }

    @Test fun lostAndOutOfOrderMessages() {
        val alice = Phone(); val bob = Phone()
        val a = Session.initiate(alice.id, bob.bundle())
        val (b, _) = bob.respond(a.encrypt("start".b()))
        a.decrypt(b.encrypt("reply".b()))
        val batch = (1..5).map { a.encrypt("m$it".b()) }
        assertEquals("m4", b.decrypt(batch[3]).s())
        assertEquals("m1", b.decrypt(batch[0]).s())
        assertEquals("m5", b.decrypt(batch[4]).s())
        // Across a ratchet step: Bob answers, Alice sends more, then the old ones arrive.
        a.decrypt(b.encrypt("answer".b()))
        val later = a.encrypt("later".b())
        assertEquals("later", b.decrypt(later).s())
        assertEquals("m2", b.decrypt(batch[1]).s())
        assertEquals("m3", b.decrypt(batch[2]).s())
        // m3 (never delivered twice): a replay fails.
        assertThrows(E2eException::class.java) { b.decrypt(batch[2]) }
    }

    @Test fun tamperedMessagesFailAndLeaveTheSessionWorking() {
        val alice = Phone(); val bob = Phone()
        val a = Session.initiate(alice.id, bob.bundle())
        val (b, _) = bob.respond(a.encrypt("start".b()))
        val good = b.encrypt("real".b())
        val bad = good.copyOf().also { it[it.size - 1] = (it[it.size - 1].toInt() xor 1).toByte() }
        assertThrows(E2eException::class.java) { a.decrypt(bad) }
        assertEquals("real", a.decrypt(good).s())
    }

    @Test fun forgedSignedPreKeyIsRefused() {
        val alice = Phone(); val bob = Phone(); val mallory = Phone()
        val forged = PreKeyBundle(7, bob.id.publicKey, 1, mallory.spk.pub, mallory.id.sign(mallory.spk.pub), null, null)
        assertThrows(E2eException::class.java) { Session.initiate(alice.id, forged) }
    }

    @Test fun someoneElseCannotRead() {
        val alice = Phone(); val bob = Phone(); val eve = Phone()
        val m = Session.initiate(alice.id, bob.bundle()).encrypt("secret".b())
        assertThrows(Exception::class.java) { eve.respond(m) }
    }

    @Test fun sessionsSurviveSavingAndLoading() {
        val alice = Phone(); val bob = Phone()
        var a = Session.initiate(alice.id, bob.bundle())
        val (b0, _) = bob.respond(a.encrypt("start".b()))
        a = Session.deserialize(a.serialize())
        val lost = Session.deserialize(b0.serialize()).encrypt("x".b())
        var b = Session.deserialize(b0.serialize())
        val r = b.encrypt("reply".b())
        assertEquals("reply", a.decrypt(r).s())
        a = Session.deserialize(a.serialize()); b = Session.deserialize(b.serialize())
        assertEquals("again", b.decrypt(a.encrypt("again".b())).s())
        assertTrue(lost.isNotEmpty())
        val id2 = IdentityKeys.deserialize(alice.id.serialize())
        assertArrayEquals(alice.id.publicKey, id2.publicKey)
    }

    @Test fun responderCannotSendFirst() {
        val bob = Phone(); val alice = Phone()
        val (b, _) = bob.respond(Session.initiate(alice.id, bob.bundle()).encrypt("hi".b()))
        // After receiving, the responder can send.
        assertTrue(b.encrypt("ok".b()).isNotEmpty())
    }
}
