package com.hashir.hisaab.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Small settings store. Values are exposed as a StateFlow snapshot so screens update when they change. */
class Prefs(context: Context) {
    private val sp: SharedPreferences = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    data class Snapshot(
        val currency: String,
        val accounts: List<String>,
        val sheetUrl: String,
        val sheetToken: String,
        val syncHours: Int,
        val lastSyncAt: Long,
        val lastSyncMessage: String,
        val autoAccept: Boolean,
        val smsEnabled: Boolean,
        val learnMode: Boolean,
        val watchedApps: Map<String, String>,
        val startOfMonthDay: Int,
        val askedNotificationPerm: Boolean,
        /** Starting amount per account in paisa, so balances match what the banking app shows. Stored in rupees. */
        val openingBalances: Map<String, Long>,
        /** Carry each category's unspent (or overspent) budget into the next month. */
        val rollover: Boolean,
        /** Ask for fingerprint, face or screen lock when opening the app. */
        val appLock: Boolean,
        /** Start of the last budget month a monthly summary was sent for. */
        val lastRecap: Long,
        /** When everything was last copied to the Sheet's Backup tab. */
        val lastBackupAt: Long,
        /** Why the last automatic backup didn't work, or empty. */
        val backupProblem: String,
        /** Back up after each sync when something changed. Off means only when you tap Back up now. */
        val autoBackup: Boolean,
        /** Which set of built-in accounts and apps has been added, so new ones (like JazzCash) are added once. */
        val defaultsVersion: Int,
        /** Banks whose alert emails your Sheet's script reads: sender address or domain = account. */
        val emailSources: Map<String, String>,
        /** The list last accepted by the script, so it's only sent again after a change. */
        val emailSourcesSent: String,
        /** Why the script didn't take the list, or empty. */
        val emailProblem: String,
        /** When the app found its saved data locked for good and set it aside to start empty, or 0. */
        val dbSetAsideAt: Long,
        /** When Start from scratch last wiped the app's data, or 0. */
        val resetAt: Long,
        /** The account for the widget's second + button and the quick-add shortcut, or empty to pick one. */
        val quickAccountSetting: String,
        /** Fingerprint of the last backup sent, so an automatic backup is skipped when nothing changed. */
        val lastBackupHash: String,
        /** A random id for this install, written with each backup. */
        val deviceId: String,
        /** Until when the "not backed up" card on Home stays hidden after Later. */
        val backupNagUntil: Long,
        /** Last time the Sheet's backup was known to match the app (a backup, a restore, or nothing changed). */
        val backupCheckedAt: Long,
        /** SMS sender names you tied to an account, like "8558" or "HBL-ALERT", to the account name. */
        val smsSenders: Map<String, String>,
        /** Also read payment alerts from apps you haven't linked; they wait in To confirm. */
        val readAllApps: Boolean,
        /** Keeps a small notification so Android doesn't stop the payment reader. */
        val keepReading: Boolean,
    ) {
        /** Your pick if it's still an account, otherwise SadaPay if you have it, otherwise your second account. */
        val quickAccount: String?
            get() = quickAccountSetting.takeIf { it in accounts }
                ?: accounts.firstOrNull { it.equals("SadaPay", true) } ?: accounts.getOrNull(1)
    }

    private val _state = MutableStateFlow(read())
    val state: StateFlow<Snapshot> get() = _state
    val now: Snapshot get() = _state.value

    private fun read() = Snapshot(
        currency = sp.getString("currency", "Rs") ?: "Rs",
        accounts = (sp.getString("accounts", null) ?: DEFAULT_ACCOUNTS)
            .split("|").map { it.trim() }.filter { it.isNotEmpty() },
        sheetUrl = sp.getString("sheetUrl", "") ?: "",
        sheetToken = sp.getString("sheetToken", "") ?: "",
        syncHours = sp.getInt("syncHours", 6),
        lastSyncAt = sp.getLong("lastSyncAt", 0),
        lastSyncMessage = sp.getString("lastSyncMessage", "") ?: "",
        autoAccept = sp.getBoolean("autoAccept", false),
        smsEnabled = sp.getBoolean("smsEnabled", false),
        learnMode = sp.getBoolean("learnMode", false),
        watchedApps = parseApps(sp.getString("watchedApps", null) ?: DEFAULT_APPS),
        startOfMonthDay = sp.getInt("startOfMonthDay", 1),
        askedNotificationPerm = sp.getBoolean("askedNotificationPerm", false),
        openingBalances = parseApps(sp.getString("openingBalances", "") ?: "")
            .mapNotNull { (k, v) -> v.toDoubleOrNull()?.let { k to Money.fromRupees(it) } }.toMap(),
        rollover = sp.getBoolean("rollover", false),
        appLock = sp.getBoolean("appLock", false),
        lastRecap = sp.getLong("lastRecap", 0),
        lastBackupAt = sp.getLong("lastBackupAt", 0),
        backupProblem = sp.getString("backupProblem", "") ?: "",
        autoBackup = sp.getBoolean("autoBackup", true),
        defaultsVersion = sp.getInt("defaultsVersion", 0),
        emailSources = parseApps(sp.getString("emailSources", null) ?: DEFAULT_EMAIL_SOURCES),
        emailSourcesSent = sp.getString("emailSourcesSent", "") ?: "",
        emailProblem = sp.getString("emailProblem", "") ?: "",
        dbSetAsideAt = sp.getLong("dbSetAsideAt", 0),
        resetAt = sp.getLong("resetAt", 0),
        quickAccountSetting = sp.getString("quickAccount", "") ?: "",
        lastBackupHash = sp.getString("lastBackupHash", "") ?: "",
        deviceId = sp.getString("deviceId", "") ?: "",
        backupNagUntil = sp.getLong("backupNagUntil", 0L),
        backupCheckedAt = sp.getLong("backupCheckedAt", 0L),
        smsSenders = parseApps(sp.getString("smsSenders", "") ?: ""),
        readAllApps = sp.getBoolean("readAllApps", true),
        keepReading = sp.getBoolean("keepReading", true),
    )

    fun edit(block: SharedPreferences.Editor.() -> Unit) {
        sp.edit().apply(block).apply()
        _state.value = read()
    }

    fun setAccounts(list: List<String>) = edit { putString("accounts", list.joinToString("|")) }
    fun setOpening(account: String, amount: Long) {
        val m = now.openingBalances.toMutableMap()
        if (amount == 0L) m.remove(account) else m[account] = amount
        edit { putString("openingBalances", openingText(m)) }
    }

    private fun openingText(m: Map<String, Long>) =
        m.filterValues { it != 0L }.entries.joinToString("\n") { "${it.key}=${Money.toRupees(it.value)}" }

    /** The app keeps accounts in its database; this copy is what screens read. Repo keeps them the same. */
    fun setAccountsAndOpening(list: List<String>, opening: Map<String, Long>) = edit {
        putString("accounts", list.joinToString("|"))
        putString("openingBalances", openingText(opening))
    }

    fun setEmailSources(map: Map<String, String>) =
        edit { putString("emailSources", map.entries.joinToString("\n") { "${it.key}=${it.value}" }) }

    fun setSmsSenders(map: Map<String, String>) =
        edit { putString("smsSenders", map.entries.joinToString("\n") { "${it.key}=${it.value}" }) }

    fun setWatchedApps(map: Map<String, String>) =
        edit { putString("watchedApps", map.entries.joinToString("\n") { "${it.key}=${it.value}" }) }

    companion object {
        const val DEFAULT_EMAIL_SOURCES = "ubl.com.pk=UBL"

        /** The JazzCash app on Google Play. */
        const val JAZZCASH_APP = "com.techlogix.mobilinkcustomer"

        const val DEFAULT_ACCOUNTS = "Cash|SadaPay|UBL|Easypaisa|NayaPay|JazzCash"

        /** Package name = account it belongs to. Editable in Settings > Detection. */
        const val DEFAULT_APPS = "pk.com.telenor.phoenix=Easypaisa\n" +
            "com.nayapay.app=NayaPay\n" +
            "app.com.brd=UBL\n" +
            "$JAZZCASH_APP=JazzCash\n" +
            "com.sadapay.app=SadaPay"

        fun parseApps(s: String): Map<String, String> = s.lines()
            .mapNotNull { line ->
                val i = line.indexOf('=')
                if (i <= 0) null else line.substring(0, i).trim() to line.substring(i + 1).trim()
            }.filter { it.first.isNotEmpty() }.toMap()
    }
}
