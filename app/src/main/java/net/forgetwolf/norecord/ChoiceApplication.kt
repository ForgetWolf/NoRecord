package net.forgetwolf.norecord

import android.app.Application
import net.forgetwolf.norecord.config.SettingsRepository

class ChoiceApplication : Application() {
    val settings by lazy { SettingsRepository(this) }
    override fun onCreate() {
        super.onCreate()
        settings.start()
    }
}
