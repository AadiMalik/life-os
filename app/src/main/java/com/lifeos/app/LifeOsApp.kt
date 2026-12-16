package com.lifeos.app

import android.app.Application
import com.lifeos.app.data.db.LifeOsDatabase
import com.lifeos.app.data.prefs.UserPrefs

/** Holds the app's single instances. Kept manual (no DI framework) while the app is small. */
class AppContainer(app: Application) {
    val database: LifeOsDatabase by lazy { LifeOsDatabase.create(app) }
    val prefs: UserPrefs by lazy { UserPrefs(app) }
}

class LifeOsApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
