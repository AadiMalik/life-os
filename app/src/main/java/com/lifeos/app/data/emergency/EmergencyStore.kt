package com.lifeos.app.data.emergency

import android.content.Context
import com.lifeos.app.domain.Emergency
import com.lifeos.app.domain.SosContact
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

/**
 * SOS contacts and the lock-screen card setting. SharedPreferences (not the database) so the
 * reboot receiver can read them quickly; the list is tiny.
 */
class EmergencyStore(context: Context) {
    private val prefs = context.getSharedPreferences("emergency", Context.MODE_PRIVATE)
    private val _contacts = MutableStateFlow(load())
    val contacts: StateFlow<List<SosContact>> = _contacts

    /** The family member whose card is on the lock screen, or null when it is off. */
    var lockScreenMemberId: Long?
        get() = prefs.getLong(KEY_LOCK, -1).takeIf { it >= 0 }
        set(value) = prefs.edit().putLong(KEY_LOCK, value ?: -1).apply()

    fun add(contact: SosContact): Boolean {
        val now = _contacts.value
        if (now.size >= Emergency.MAX_CONTACTS || now.any { it.phone == contact.phone }) return false
        save(now + contact)
        return true
    }

    fun remove(contact: SosContact) = save(_contacts.value - contact)

    /** From a backup. */
    fun replaceAll(list: List<SosContact>) = save(list.distinctBy { it.phone }.take(Emergency.MAX_CONTACTS))

    fun clear() {
        prefs.edit().clear().apply()
        _contacts.value = emptyList()
    }

    private fun save(list: List<SosContact>) {
        val arr = JSONArray()
        list.forEach { arr.put(JSONObject().put("name", it.name).put("phone", it.phone)) }
        prefs.edit().putString(KEY_CONTACTS, arr.toString()).apply()
        _contacts.value = list
    }

    private fun load(): List<SosContact> {
        val raw = prefs.getString(KEY_CONTACTS, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i -> arr.getJSONObject(i).let { SosContact(it.getString("name"), it.getString("phone")) } }
        }.getOrDefault(emptyList())
    }

    private companion object {
        const val KEY_CONTACTS = "contacts"
        const val KEY_LOCK = "lock_member"
    }
}
