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
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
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
        watchForWidget()
    }

    /**
     * Redraws the home-screen widget whenever payments, categories or budget settings change, and once
     * just after each new budget month starts, so it never shows stale numbers.
     */
    @OptIn(kotlinx.coroutines.FlowPreview::class)
    private fun watchForWidget() {
        val settings = repo.prefs.state.map { listOf(it.startOfMonthDay, it.rollover, it.currency, it.accounts, it.appLock) }
            .distinctUntilChanged()
        appScope.launch {
            combine(settings, repo.db.categories().all(), repo.db.txns().netByAccount()) { s, _, _ -> s }
                .drop(1)
                .debounce(1_000)
                .collect { com.hashir.hisaab.widget.HisaabWidget.refresh(this@HisaabApp) }
        }
        appScope.launch {
            settings.collect {
                val p = repo.prefs.now
                Workers.scheduleWidgetAt(this@HisaabApp, com.hashir.hisaab.data.Periods.period(0, p.startOfMonthDay).end)
            }
        }
    }

    companion object {
        lateinit var instance: HisaabApp
            private set
    }
}

val repo: Repo get() = HisaabApp.instance.repo
