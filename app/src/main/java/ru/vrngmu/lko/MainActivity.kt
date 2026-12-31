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
                        prepare = viewModel::prepareLogin, onCancel = viewModel::logout,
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

                val sections by viewModel.sectionStates.collectAsState()
                val dashboardFailed by viewModel.dashboardFailed.collectAsState()
                Cabinet(notifications, viewModel::refreshNotifications,
                    studentName = userProfile?.fullName.orEmpty(), studentGroup = userProfile?.group.orEmpty(),
                    studentId = userProfile?.personalNumber.orEmpty(),
                    history = history, unread = unread, showInbox = showInbox, onRead = {
                        viewModel.openInbox.value = false
                        viewModel.markRead()
                    }) { route, open ->
                    val state = sections[route]
                    if (route in listOf("grades", "orders", "services")) {
                        LaunchedEffect(route) { viewModel.loadSection(route) }
                    }
                    val retry = { viewModel.loadSection(route, true) }
                    when (route) {
                        "dashboard" -> {
                            DashboardScreen(
                                userProfile = userProfile,
                                news = news,
                                groupMates = groupMates,
                                onProfile = { open("profile") },
                                retry = if (dashboardFailed) viewModel::refreshDashboard else null,
                                onOpenGrades = { open("grades") },
                                onOpenServices = { open("services") },
                                onOpenOrders = { open("orders") }
                            )
                        }

                        "progress" -> {
                            ProgressScreen(userProfile?.course ?: 0, viewModel.timetable::gradeMonth,
                                loadLesson = { day, index ->
                                    viewModel.timetable.gradeLesson(day, index, userProfile?.group.orEmpty())
                                }) {
                                LaunchedEffect(Unit) { viewModel.loadSection("grades") }
                                SectionContent(sections["grades"], "Зачётная книжка", { viewModel.loadSection("grades", true) }) {
                                    GradesScreen(semesterGrades, showAll = true) { viewModel.loadSection("grades", true) }
                                }
                            }
                        }

                        "grades" -> {
                            SectionContent(state, "Зачётная книжка", retry) { GradesScreen(semesterGrades, refresh = retry) }
                        }

                        "schedule" -> {
                            ScheduleScreen(viewModel.timetable, userProfile?.group.orEmpty(), viewModel::logout)
                        }

                        "services" -> {
                            ServicesScreen(services, viewModel.networkClient, state, retry)
                        }

                        "orders" -> {
                            SectionContent(state, "Приказы", retry) { OrdersScreen(orders) { open("dashboard") } }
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
