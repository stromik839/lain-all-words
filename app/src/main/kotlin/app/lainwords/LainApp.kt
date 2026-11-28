package app.lainwords

import android.app.Application
import app.lainwords.data.Library
import app.lainwords.data.SettingsStore

class LainApp : Application() {
    lateinit var settings: SettingsStore
        private set
    lateinit var library: Library
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        app.lainwords.data.Diagnostics.install(this)
        settings = SettingsStore(this)
        library = Library(this)
    }

    companion object {
        lateinit var instance: LainApp
            private set
    }
}
