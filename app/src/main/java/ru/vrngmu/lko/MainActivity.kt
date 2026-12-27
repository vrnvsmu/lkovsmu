package ru.vrngmu.lko

import android.os.Bundle
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import ru.vrngmu.lko.account.OPEN_GRADES
import ru.vrngmu.lko.account.notificationsAllowed
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.*
import ru.vrngmu.lko.ui.screens.*
import ru.vrngmu.lko.ui.theme.VrngmuLkoTheme
import ru.vrngmu.lko.ui.viewmodel.MainViewModel
import ru.vrngmu.lko.ui.viewmodel.UiState
import coil.Coil
import coil.ImageLoader

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) requestFastDisplay()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == OPEN_GRADES) viewModel.openInbox.value = true
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null && intent.action == OPEN_GRADES) viewModel.openInbox.value = true
        requestFastDisplay()

        val resolver = applicationContext.contentResolver
        val picker = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) viewModel.openArchive { resolver.openInputStream(uri) }
        }
        setContent {
            VrngmuLkoTheme {
                val uiState by viewModel.uiState.collectAsState()
                val archive by viewModel.snapshot.collectAsState()
                if (archive.isNotEmpty()) {
                    OfflineScreen(archive, viewModel::closeArchive)
                    return@VrngmuLkoTheme
                }
                if (uiState !is UiState.Success) {
                    LoginScreen(uiState = uiState, onRetry = viewModel::resumeAccount, onLoginClick = viewModel::loginAndLoadData,
                        onCheck = viewModel::checkConnection, onCancel = viewModel::logout,
                        onOpenArchive = { picker.launch(arrayOf("*/*")) })
                    return@VrngmuLkoTheme
                }

                DisposableEffect(viewModel.networkClient) {
                    val loader = ImageLoader.Builder(applicationContext)
                        .okHttpClient(viewModel.networkClient.client)
                        .diskCachePolicy(coil.request.CachePolicy.DISABLED)
                        .build()
                    Coil.setImageLoader(loader)
                    onDispose { Coil.reset(); loader.shutdown() }
                }
                val account = viewModel.account
                val remembered by account.remembered.collectAsState()
                val alerts by account.enabled.collectAsState()
                val status by account.status.collectAsState()
                val history by account.history.collectAsState()
                val unread by account.unread.collectAsState()
                val showInbox by viewModel.openInbox.collectAsState()
                var allowed by remember { mutableStateOf(notificationsAllowed(this@MainActivity)) }
                val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
                    allowed = notificationsAllowed(this@MainActivity)
                }
                DisposableEffect(Unit) {
                    val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
                        if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) allowed = notificationsAllowed(this@MainActivity)
                    }
                    lifecycle.addObserver(observer)
                    onDispose { lifecycle.removeObserver(observer) }
                }
                LaunchedEffect(alerts) {
                    if (alerts && Build.VERSION.SDK_INT >= 33 && !allowed) {
                        permission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                    }
                }
                val notifications by viewModel.notifications.collectAsState()
                val userProfile by viewModel.userProfile.collectAsState()
                val semesterGrades by viewModel.semesterGrades.collectAsState()
                val groupMates by viewModel.groupMates.collectAsState()
                val news by viewModel.news.collectAsState()
                val orders by viewModel.orders.collectAsState()
                val services by viewModel.services.collectAsState()

                val failed by viewModel.failedSections.collectAsState()
                val notices = listOfNotNull(
                    if (viewModel.networkClient.http) "HTTP · Соединение без шифрования" else null,
                    if (failed.isNotEmpty()) "Не удалось загрузить: ${failed.joinToString()}." else null
                )
                Cabinet(notices, notifications, viewModel::refreshNotifications,
                    history = history, unread = unread, showInbox = showInbox, onRead = {
                        viewModel.openInbox.value = false
                        viewModel.markRead()
                    }) { route, open ->
                    when (route) {
                        "dashboard" -> {
                            DashboardScreen(
                                userProfile = userProfile,
                                news = news,
                                groupMates = groupMates,
                                onProfile = { open("profile") },
                                onOpenGrades = { open("grades") },
                                onOpenServices = { open("services") },
                                onOpenOrders = { open("orders") }
                            )
                        }

                        "grades" -> {
                            GradesScreen(semesterGrades = semesterGrades)
                        }

                        "schedule" -> {
                            ScheduleScreen(viewModel.timetable, userProfile?.group.orEmpty(), viewModel::logout)
                        }

                        "services" -> {
                            ServicesScreen(services = services)
                        }

                        "orders" -> {
                            OrdersScreen(orders) { open("dashboard") }
                        }

                        "profile" -> {
                            ProfileScreen(
                                userProfile = userProfile,
                                onLogoutClick = viewModel::logout,
                                remembered = remembered, alerts = alerts, allowed = allowed, status = status,
                                onAlerts = { viewModel.monitor(it) },
                                onPoll = { viewModel.monitor() },
                                settings = {
                                    startActivity(Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                        .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, packageName))
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}
