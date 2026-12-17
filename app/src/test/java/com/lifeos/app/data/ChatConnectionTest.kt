package com.lifeos.app.data

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.lifeos.app.data.chat.ChatApi
import com.lifeos.app.data.chat.ChatConnection
import com.lifeos.app.data.chat.ChatEngine
import com.lifeos.app.data.chat.ChatLink
import com.lifeos.app.data.chat.HttpChatApi
import com.lifeos.app.data.chat.PublicKey
import com.lifeos.app.data.chat.SignedKey
import com.lifeos.app.data.db.LifeOsDatabase
import com.lifeos.app.domain.chat.IdentityKeys
import com.lifeos.app.domain.chat.MessageStatus
import com.lifeos.app.domain.chat.PreKeyBundle
import com.lifeos.app.domain.chat.Session
import com.lifeos.app.domain.chat.X25519Pair
import com.lifeos.app.domain.chat.ChatPayload
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.concurrent.CopyOnWriteArrayList

@RunWith(RobolectricTestRunner::class)
class ChatConnectionTest {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private val server = MockWebServer()
    private val http = OkHttpClient()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var db: LifeOsDatabase
    private val got = CopyOnWriteArrayList<JSONObject>()
    @Volatile private var serverSide: WebSocket? = null

    /** Bilal, a phone simulated inside the test. */
    private val bilal = IdentityKeys.generate()
    private val bilalSpk = X25519Pair.generate()
    private var published: String? = null

    private val api = object : ChatApi {
        override suspend fun oneTimeKeyCount() = 50
        override suspend fun putKeys(registrationId: Int, identityKey: String, signedPreKey: SignedKey, oneTime: List<PublicKey>) { published = identityKey }
        override suspend fun addOneTimeKeys(keys: List<PublicKey>) {}
        override suspend fun uploadMedia(sealed: ByteArray) = error("unused")
        override suspend fun downloadMedia(id: String): ByteArray? = null
        override suspend fun bundle(uid: String) = PreKeyBundle(1, bilal.publicKey, 1, bilalSpk.pub, bilal.sign(bilalSpk.pub), null, null)
    }

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(app, LifeOsDatabase::class.java).allowMainThreadQueries().build()
        server.enqueue(MockResponse().withWebSocketUpgrade(object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) { serverSide = webSocket }
            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { webSocket.close(1000, null) }
            override fun onMessage(webSocket: WebSocket, text: String) {
                val m = JSONObject(text)
                got += m
                when (m.getString("type")) {
                    "hello" -> webSocket.send("""{"type":"ready","uid":"ayesha"}""")
                    "send" -> webSocket.send(JSONObject().put("type", "sent").put("id", m.getString("id")).toString())
                }
            }
        }))
        server.start()
    }

    @After fun tearDown() { scope.cancel(); runCatching { serverSide?.cancel() }; runCatching { server.shutdown() }; db.close() }

    private fun waitUntil(what: String, ok: () -> Boolean) {
        repeat(300) { if (ok()) return; Thread.sleep(20) }
        throw AssertionError("timed out waiting for $what; server got $got")
    }

    @Test fun helloSendReceiveAck() = runBlocking {
        val engine = ChatEngine(db, api, com.lifeos.app.data.records.RecordFiles(java.nio.file.Files.createTempDirectory("chat").toFile()) { null })
        val conn = ChatConnection(server.url("").toString().trimEnd('/'), { "id-token" }, engine, http, scope)
        engine.sendText("bilal", "queued while offline")
        conn.start()
        waitUntil("online") { conn.state.value == ChatLink.Online }
        assertEquals("id-token", got.first { it.getString("type") == "hello" }.getString("token"))
        waitUntil("sent") { runBlocking { db.chatDao().observeThread("bilal").first().single().status } == MessageStatus.Sent.name }

        // Bilal decrypts what reached the server and answers.
        val wire = ChatEngine.dec(got.first { it.getString("type") == "send" }.getString("body"))
        val (session, first) = Session.respond(bilal, com.lifeos.app.domain.chat.PreKeyMessage.parse(wire), bilalSpk, null)
        assertEquals("queued while offline", ChatPayload.decode(first)!!.text)
        val reply = session.encrypt(ChatPayload.text("r1", "mil gaya", System.currentTimeMillis()).encode())
        serverSide!!.send(JSONObject().put("type", "msg").put("id", "srv-1").put("from", "bilal").put("sentAt", 1).put("body", ChatEngine.enc(reply)).toString())
        waitUntil("ack") { got.any { it.getString("type") == "ack" } }
        assertEquals("srv-1", got.first { it.getString("type") == "ack" }.getJSONArray("ids").getString(0))
        assertEquals("mil gaya", db.chatDao().observeThread("bilal").first().last().text)
        assertTrue(published != null)
        conn.stop()
        assertEquals(ChatLink.Offline, conn.state.value)
    }

    @Test fun noServerAddressMeansNotSetUp() {
        val conn = ChatConnection("", { "t" }, ChatEngine(db, api, com.lifeos.app.data.records.RecordFiles(java.nio.file.Files.createTempDirectory("chat").toFile()) { null }), http, scope)
        conn.start()
        assertEquals(ChatLink.NotSetUp, conn.state.value)
    }

    @Test fun httpApiReadsBundles() = runBlocking {
        val s = MockWebServer()
        s.enqueue(MockResponse().setBody("""{"uid":"b","registrationId":5,"identityKey":"${ChatEngine.enc(bilal.publicKey)}","signedPreKey":{"id":1,"key":"${ChatEngine.enc(bilalSpk.pub)}","signature":"${ChatEngine.enc(bilal.sign(bilalSpk.pub))}"}}"""))
        s.enqueue(MockResponse().setResponseCode(404).setBody("""{"error":"that user has not set up chat yet"}"""))
        s.start()
        val api = HttpChatApi(s.url("").toString().trimEnd('/'), { "tok" }, http)
        val b = api.bundle("b")!!
        assertEquals(5, b.registrationId)
        assertEquals(null, b.oneTimePreKeyId)
        assertEquals("Bearer tok", s.takeRequest().getHeader("Authorization"))
        assertEquals(null, api.bundle("nobody"))
        s.shutdown()
    }

    @Test fun pushWakeUpFetchesThenReturns() = runBlocking {
        val engine = ChatEngine(db, api, com.lifeos.app.data.records.RecordFiles(java.nio.file.Files.createTempDirectory("chat").toFile()) { null })
        var readyCalls = 0
        val conn = ChatConnection(server.url("").toString().trimEnd('/'), { "id-token" }, engine, http, scope) { readyCalls++ }
        val started = System.currentTimeMillis()
        conn.fetchNow(timeoutMs = 10_000)
        // Connected, ran the ready hook (push token), waited for the quiet, and came back well before the timeout.
        assertEquals(ChatLink.Online, conn.state.value)
        assertEquals(1, readyCalls)
        assertTrue(System.currentTimeMillis() - started in 1_900L..9_000L)
        conn.stop()
    }

    @Test fun httpPushTokenAndMedia() = runBlocking {
        val s = MockWebServer()
        s.enqueue(MockResponse().setBody("""{"ok":true}"""))
        s.enqueue(MockResponse().setBody("""{"id":"123e4567-e89b-12d3-a456-426614174000","size":3}"""))
        s.enqueue(MockResponse().setBody(okio.Buffer().write(byteArrayOf(1, 2, 3))))
        s.enqueue(MockResponse().setResponseCode(404).setBody("""{"error":"gone"}"""))
        s.start()
        val api = HttpChatApi(s.url("").toString().trimEnd('/'), { "tok" }, http)
        api.setPushToken("fcm-token")
        val put = s.takeRequest()
        assertEquals("PUT", put.method); assertEquals("/v1/push", put.path)
        assertEquals("fcm-token", JSONObject(put.body.readUtf8()).getString("token"))
        assertEquals("123e4567-e89b-12d3-a456-426614174000", api.uploadMedia(byteArrayOf(9, 9, 9)))
        val up = s.takeRequest()
        assertEquals("application/octet-stream", up.getHeader("Content-Type"))
        assertEquals(3L, up.bodySize)
        assertTrue(api.downloadMedia("123e4567-e89b-12d3-a456-426614174000")!!.contentEquals(byteArrayOf(1, 2, 3)))
        assertEquals(null, api.downloadMedia("123e4567-e89b-12d3-a456-426614174000"))
        s.shutdown()
    }
}
