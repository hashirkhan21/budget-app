package com.hashir.hisaab

import android.app.Application
import com.hashir.hisaab.data.AppDb
import com.hashir.hisaab.data.Prefs
import com.hashir.hisaab.data.Repo
import com.hashir.hisaab.reminders.Notifier
import com.hashir.hisaab.sync.Workers
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class HisaabApp : Application() {
    lateinit var repo: Repo
        private set
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        instance = this
        repo = Repo(AppDb.get(this), Prefs(this), this)
        Notifier.createChannels(this)
        appScope.launch {
            repo.seedIfEmpty(); repo.ensureAccounts(); repo.upgradeDefaults()
            com.hashir.hisaab.widget.QuickShortcut.update(this@HisaabApp)
        }
        Workers.schedule(this)
    }

    companion object {
        lateinit var instance: HisaabApp
            private set
    }
}

val repo: Repo get() = HisaabApp.instance.repo
