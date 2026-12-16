package com.lifeos.app.data.prefs

import android.content.Context
import com.lifeos.app.domain.LockRules
import com.lifeos.app.domain.PinHash

/**
 * App-lock settings. SharedPreferences (not DataStore) so the lock is known synchronously,
 * before the first frame, and nothing private ever flashes on screen.
 */
class LockStore(context: Context) {
    private val prefs = context.getSharedPreferences("app_lock", Context.MODE_PRIVATE)

    val enabled: Boolean get() = prefs.getString(HASH, null) != null
    var useBiometric: Boolean
        get() = prefs.getBoolean(BIOMETRIC, false)
        set(value) { prefs.edit().putBoolean(BIOMETRIC, value).apply() }

    /** Length of the PIN, so the lock screen can check as soon as enough digits are typed. */
    val pinLength: Int get() = prefs.getInt(LENGTH, 4)

    fun setPin(pin: String) {
        val salt = PinHash.newSalt()
        prefs.edit().putString(SALT, salt).putString(HASH, PinHash.hash(pin, salt)).putInt(LENGTH, pin.length).putInt(FAILURES, 0).apply()
    }

    fun disable() {
        prefs.edit().clear().apply()
    }

    /** Milliseconds before another try is allowed. */
    fun waitRemaining(now: Long = System.currentTimeMillis()): Long =
        LockRules.waitRemaining(prefs.getInt(FAILURES, 0), prefs.getLong(LAST_FAILURE, 0), now)

    /** Checks the PIN; counts failures so repeated guessing has to wait. */
    fun check(pin: String, now: Long = System.currentTimeMillis()): Boolean {
        val salt = prefs.getString(SALT, null) ?: return false
        val hash = prefs.getString(HASH, null) ?: return false
        if (waitRemaining(now) > 0) return false
        val ok = PinHash.matches(pin, salt, hash)
        if (ok) prefs.edit().putInt(FAILURES, 0).apply()
        else prefs.edit().putInt(FAILURES, prefs.getInt(FAILURES, 0) + 1).putLong(LAST_FAILURE, now).apply()
        return ok
    }

    fun resetFailures() {
        prefs.edit().putInt(FAILURES, 0).apply()
    }

    private companion object {
        const val SALT = "salt"
        const val HASH = "hash"
        const val BIOMETRIC = "biometric"
        const val LENGTH = "length"
        const val FAILURES = "failures"
        const val LAST_FAILURE = "last_failure"
    }
}
