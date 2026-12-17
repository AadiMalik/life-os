package com.lifeos.app.data.chat

import com.lifeos.app.domain.chat.PreKeyBundle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

class ChatHttpException(val status: Int, message: String) : IOException(message)

/** A Life OS user found on the server. */
data class ChatUser(val uid: String, val name: String)

/** The chat server's HTTPS API (server/README.md), signed in with the Firebase ID token. */
class HttpChatApi(
    private val baseUrl: String,
    private val token: suspend () -> String?,
    private val http: OkHttpClient,
) : ChatBackend {
    private val json = "application/json; charset=utf-8".toMediaType()

    private suspend fun call(method: String, path: String, body: JSONObject? = null): JSONObject? {
        val t = token() ?: throw ChatHttpException(401, "not signed in")
        val req = Request.Builder().url(baseUrl + path).header("Authorization", "Bearer $t")
            .method(method, body?.toString()?.toRequestBody(json)).build()
        return withContext(Dispatchers.IO) {
            http.newCall(req).execute().use { res ->
                val text = res.body?.string().orEmpty()
                when {
                    res.code == 404 -> null
                    !res.isSuccessful -> throw ChatHttpException(res.code, runCatching { JSONObject(text).optString("error") }.getOrNull() ?: "server answered ${res.code}")
                    else -> JSONObject(text)
                }
            }
        }
    }

    suspend fun me(): JSONObject = call("GET", "/v1/me")!!

    /** STUN / TURN for a call (server/src/turn.ts). */
    override suspend fun iceServers(): List<com.lifeos.app.data.call.IceServer> {
        val arr = call("GET", "/v1/turn")?.optJSONArray("iceServers") ?: return PUBLIC_STUN
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            val urls = o.getJSONArray("urls").let { u -> (0 until u.length()).map { u.getString(it) } }
            com.lifeos.app.data.call.IceServer(urls, o.optString("username").ifEmpty { null }, o.optString("credential").ifEmpty { null })
        }
    }

    companion object {
        val PUBLIC_STUN = listOf(com.lifeos.app.data.call.IceServer(listOf("stun:stun.l.google.com:19302")))
    }

    override suspend fun setPushToken(token: String) { call("PUT", "/v1/push", JSONObject().put("token", token)) }

    suspend fun setName(name: String) { call("PUT", "/v1/profile", JSONObject().put("name", name)) }

    override suspend fun user(uid: String): ChatUser? = call("GET", "/v1/users/$uid")?.let { ChatUser(it.getString("uid"), it.getString("name")) }

    /** Which of these email hashes are Life OS users. */
    override suspend fun matchEmails(hashes: List<String>): List<Pair<String, ChatUser>> {
        val res = call("POST", "/v1/contacts/match", JSONObject().put("emailHashes", JSONArray(hashes))) ?: return emptyList()
        val arr = res.getJSONArray("matches")
        return (0 until arr.length()).map { i -> arr.getJSONObject(i).let { it.getString("emailHash") to ChatUser(it.getString("uid"), it.getString("name")) } }
    }

    override suspend fun uploadMedia(sealed: ByteArray): String = raw(
        Request.Builder().url("$baseUrl/v1/media").post(sealed.toRequestBody("application/octet-stream".toMediaType())),
    ) { JSONObject(it.string()).getString("id") }!!

    override suspend fun downloadMedia(id: String): ByteArray? = raw(Request.Builder().url("$baseUrl/v1/media/$id").get()) { it.bytes() }

    private suspend fun <T> raw(b: Request.Builder, read: (okhttp3.ResponseBody) -> T): T? {
        val t = token() ?: throw ChatHttpException(401, "not signed in")
        val req = b.header("Authorization", "Bearer $t").build()
        return withContext(Dispatchers.IO) {
            http.newCall(req).execute().use { res ->
                when {
                    res.code == 404 -> null
                    !res.isSuccessful -> throw ChatHttpException(res.code, runCatching { JSONObject(res.body!!.string()).optString("error") }.getOrNull() ?: "server answered ${res.code}")
                    else -> read(res.body!!)
                }
            }
        }
    }

    override suspend fun oneTimeKeyCount(): Int = me().optInt("oneTimePreKeys")

    override suspend fun putKeys(registrationId: Int, identityKey: String, signedPreKey: SignedKey, oneTime: List<PublicKey>) {
        call(
            "PUT", "/v1/keys",
            JSONObject().put("registrationId", registrationId).put("identityKey", identityKey)
                .put("signedPreKey", JSONObject().put("id", signedPreKey.id).put("key", signedPreKey.key).put("signature", signedPreKey.signature))
                .put("oneTimePreKeys", keys(oneTime)),
        )
    }

    override suspend fun addOneTimeKeys(keys: List<PublicKey>) { call("POST", "/v1/keys/one-time", JSONObject().put("oneTimePreKeys", keys(keys))) }

    override suspend fun bundle(uid: String): PreKeyBundle? = call("GET", "/v1/keys/$uid")?.let { b ->
        val spk = b.getJSONObject("signedPreKey")
        val otk = b.optJSONObject("oneTimePreKey")
        PreKeyBundle(
            b.getInt("registrationId"), ChatEngine.dec(b.getString("identityKey")), spk.getInt("id"), ChatEngine.dec(spk.getString("key")),
            ChatEngine.dec(spk.getString("signature")), otk?.getInt("id"), otk?.getString("key")?.let(ChatEngine::dec),
        )
    }

    private fun keys(list: List<PublicKey>) = JSONArray(list.map { JSONObject().put("id", it.id).put("key", it.key) })
}
