package com.lifeos.app.data.chat

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract.CommonDataKinds.Email
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.telephony.TelephonyManager
import com.lifeos.app.domain.chat.ChatText
import com.lifeos.app.domain.chat.ExternalApps
import java.util.Locale

/** Opening a chat person in WhatsApp or starting a Google Meet: plain links, read only on the phone. */
object OtherApps {
    /** False when no app can open the link. */
    fun open(context: Context, url: String): Boolean = try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true
    } catch (_: ActivityNotFoundException) { false }

    /** Their WhatsApp number from the phone's contacts: by their email first, else by the exact name. */
    fun whatsAppNumber(context: Context, email: String?, name: String): String? {
        val ids = mutableSetOf<Long>()
        if (email != null) {
            context.contentResolver.query(Email.CONTENT_URI, arrayOf(Email.CONTACT_ID, Email.ADDRESS), null, null, null)?.use { c ->
                while (c.moveToNext()) if (ChatText.normalizeEmail(c.getString(1).orEmpty()) == email) ids += c.getLong(0)
            }
        }
        val country = country(context)
        context.contentResolver.query(Phone.CONTENT_URI, arrayOf(Phone.CONTACT_ID, Phone.NUMBER, Phone.DISPLAY_NAME_PRIMARY), null, null, null)?.use { c ->
            val byName = mutableListOf<String>()
            while (c.moveToNext()) {
                val number = c.getString(1) ?: continue
                if (c.getLong(0) in ids) ExternalApps.whatsAppNumber(number, country)?.let { return it }
                if (ids.isEmpty() && name.isNotBlank() && c.getString(2)?.trim().equals(name.trim(), ignoreCase = true)) byName += number
            }
            return byName.firstNotNullOfOrNull { ExternalApps.whatsAppNumber(it, country) }
        }
        return null
    }

    private fun country(context: Context): String {
        val tm = context.getSystemService(TelephonyManager::class.java)
        return listOfNotNull(tm?.simCountryIso, tm?.networkCountryIso, Locale.getDefault().country).firstOrNull { it.length == 2 }.orEmpty()
    }
}
