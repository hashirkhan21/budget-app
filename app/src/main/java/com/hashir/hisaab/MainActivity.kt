package com.hashir.hisaab

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.hashir.hisaab.data.TaskItem
import com.hashir.hisaab.data.Txn
import com.hashir.hisaab.reminders.Notifier
import com.hashir.hisaab.sync.RecurringRunner
import com.hashir.hisaab.ui.AccountsScreen
import com.hashir.hisaab.detect.ListenerHealth
import com.hashir.hisaab.ui.BatteryHelpScreen
import com.hashir.hisaab.ui.CategoriesScreen
import com.hashir.hisaab.ui.DashboardScreen
import com.hashir.hisaab.ui.DebtsScreen
import com.hashir.hisaab.ui.GoalsScreen
import com.hashir.hisaab.ui.LockScreen
import com.hashir.hisaab.ui.ReportsScreen
import com.hashir.hisaab.ui.DetectionScreen
import com.hashir.hisaab.ui.Editors
import com.hashir.hisaab.ui.HisaabTheme
import com.hashir.hisaab.ui.HomeScreen
import com.hashir.hisaab.ui.InboxScreen
import com.hashir.hisaab.ui.LocalUi
import com.hashir.hisaab.ui.RecurringScreen
import com.hashir.hisaab.ui.RemindersScreen
import com.hashir.hisaab.ui.SettingsScreen
import com.hashir.hisaab.ui.SheetSetupScreen
import com.hashir.hisaab.ui.TasksScreen
import com.hashir.hisaab.ui.TransactionsScreen
import com.hashir.hisaab.ui.UiState
import kotlinx.coroutines.launch

class MainActivity : FragmentActivity() {
    private val incoming = mutableStateOf<Intent?>(null)
    private val locked = mutableStateOf(false)
    private var backgroundSince = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) incoming.value = intent
        locked.value = savedInstanceState?.getBoolean("locked") ?: repo.prefs.now.appLock
        setContent {
            HisaabTheme {
                if (locked.value) LockScreen { unlock() } else AppRoot(incoming)
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean("locked", locked.value)
    }

    override fun onStop() {
        super.onStop()
        backgroundSince = System.currentTimeMillis()
    }

    override fun onStart() {
        super.onStart()
        if (backgroundSince > 0 && repo.prefs.now.appLock &&
            System.currentTimeMillis() - backgroundSince > AppLock.GRACE_MS) locked.value = true
    }

    fun unlock() {
        if (!AppLock.canUse(this)) { locked.value = false; return }
        AppLock.prompt(this) { locked.value = false }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        incoming.value = intent
    }

    override fun onResume() {
        super.onResume()
        val app = application as HisaabApp
        app.appScope.launch { RecurringRunner.run(app) }
        app.appScope.launch { ListenerHealth.ensure(app) }
        com.hashir.hisaab.detect.KeepReadingService.start(this)
    }

    companion object {
        const val ACTION_QUICK_ADD = "com.hashir.hisaab.QUICK_ADD"
        const val ACTION_ADD_TASK = "com.hashir.hisaab.ADD_TASK"
    }
}

private data class Tab(val route: String, val label: String, val icon: ImageVector)

private val tabs = listOf(
    Tab("home", "Home", Icons.Filled.Home),
    Tab("money", "Money", Icons.AutoMirrored.Filled.List),
    Tab("tasks", "Tasks", Icons.Filled.CheckCircle),
    Tab("reminders", "Reminders", Icons.Filled.Notifications),
)

fun NavHostController.goTab(route: String) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

@Composable
private fun AppRoot(incoming: MutableState<Intent?>) {
    val nav = rememberNavController()
    val uiScope = rememberCoroutineScope()
    val ui = remember { UiState(uiScope) }
    val ctx = LocalContext.current
    val prefs by repo.prefs.state.collectAsState()
    val pending by remember { repo.db.txns().pending() }.collectAsState(initial = emptyList())

    val notifPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 && !prefs.askedNotificationPerm &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            repo.prefs.edit { putBoolean("askedNotificationPerm", true) }
            notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    LaunchedEffect(incoming.value) {
        val i = incoming.value ?: return@LaunchedEffect
        incoming.value = null
        when (i.action) {
            MainActivity.ACTION_QUICK_ADD -> {
                val acc = i.getStringExtra("account") ?: prefs.accounts.firstOrNull() ?: "Cash"
                ui.openTxn(Txn(amount = 0L, account = acc), isNew = true)
            }
            MainActivity.ACTION_ADD_TASK -> {
                nav.goTab("tasks")
                ui.openTask(TaskItem(title = ""), isNew = true)
            }
        }
        when (i.getStringExtra(Notifier.EXTRA_OPEN)) {
            "tasks" -> nav.goTab("tasks")
            "reminders" -> nav.goTab("reminders")
            "inbox" -> nav.navigate("inbox") { launchSingleTop = true }
            "home" -> nav.goTab("home")
            "reports" -> nav.navigate("reports") { launchSingleTop = true }
        }
    }

    CompositionLocalProvider(LocalUi provides ui) {
        val entry by nav.currentBackStackEntryAsState()
        val route = entry?.destination?.route ?: "home"
        val onTab = tabs.any { route.startsWith(it.route) }
        Scaffold(
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            snackbarHost = { SnackbarHost(ui.snackbar) },
            bottomBar = {
                if (onTab) NavigationBar {
                    tabs.forEach { tab ->
                        NavigationBarItem(
                            selected = route.startsWith(tab.route),
                            onClick = { nav.goTab(tab.route) },
                            icon = {
                                if (tab.route == "home" && pending.isNotEmpty()) {
                                    BadgedBox(badge = { Badge { Text(pending.size.toString()) } }) { Icon(tab.icon, null) }
                                } else Icon(tab.icon, null)
                            },
                            label = { Text(tab.label) },
                        )
                    }
                }
            },
        ) { pad ->
            NavHost(nav, startDestination = "home", modifier = Modifier.padding(pad)) {
                composable("home") { HomeScreen(nav) }
                composable(
                    "money?cat={cat}",
                    arguments = listOf(navArgument("cat") { type = NavType.LongType; defaultValue = -1L }),
                ) { e -> TransactionsScreen(nav, e.arguments?.getLong("cat") ?: -1L) }
                composable("tasks") { TasksScreen(nav) }
                composable("reminders") { RemindersScreen(nav) }
                composable("inbox") { InboxScreen(nav) }
                composable("settings") { SettingsScreen(nav) }
                composable("categories") { CategoriesScreen(nav) }
                composable("recurring") { RecurringScreen(nav) }
                composable("accounts") { AccountsScreen(nav) }
                composable("account/{name}") { e -> com.hashir.hisaab.ui.AccountEditScreen(nav, Uri.decode(e.arguments?.getString("name") ?: "")) }
                composable("sheet") { SheetSetupScreen(nav) }
                composable("detection") { DetectionScreen(nav) }
                composable("bankapps") { com.hashir.hisaab.ui.BankAppsScreen(nav) }
                composable("battery") { BatteryHelpScreen(nav) }
                composable("dashboard") { DashboardScreen(nav) }
                composable("reports") { ReportsScreen(nav) }
                composable("goals") { GoalsScreen(nav) }
                composable("debts") { DebtsScreen(nav) }
                composable("bin") { com.hashir.hisaab.ui.RecycleBinScreen(nav) }
                composable("reset") { com.hashir.hisaab.ui.ResetScreen(nav) }
            }
        }
        Editors(ui)
    }
}
