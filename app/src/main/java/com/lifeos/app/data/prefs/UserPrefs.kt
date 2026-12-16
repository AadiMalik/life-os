package com.lifeos.app.data.prefs

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.lifeos.app.core.theme.Profession
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore("user_prefs")

data class UserProfile(
    val name: String,
    val profession: Profession,
    val onboarded: Boolean,
    val elderMode: Boolean = false,
    /** True once the one-time "create a free account?" screen was shown (or skipped). */
    val signupAsked: Boolean = true,
)

class UserPrefs(private val context: Context) {
    private val nameKey = stringPreferencesKey("name")
    private val professionKey = stringPreferencesKey("profession")
    private val onboardedKey = booleanPreferencesKey("onboarded")
    private val elderKey = booleanPreferencesKey("elder_mode")
    private val signupAskedKey = booleanPreferencesKey("signup_asked")

    val profile: Flow<UserProfile> = context.dataStore.data.map {
        UserProfile(
            name = it[nameKey] ?: "",
            profession = Profession.fromKey(it[professionKey]),
            onboarded = it[onboardedKey] ?: false,
            elderMode = it[elderKey] ?: false,
            signupAsked = it[signupAskedKey] ?: false,
        )
    }

    suspend fun save(name: String, profession: Profession) {
        context.dataStore.edit {
            it[nameKey] = name
            it[professionKey] = profession.name
            it[onboardedKey] = true
        }
    }

    suspend fun setElderMode(enabled: Boolean) {
        context.dataStore.edit { it[elderKey] = enabled }
    }

    suspend fun markSignupAsked() {
        context.dataStore.edit { it[signupAskedKey] = true }
    }

    /** Back to a fresh install: the app shows onboarding again. */
    suspend fun clear() {
        context.dataStore.edit { it.clear() }
    }
}
