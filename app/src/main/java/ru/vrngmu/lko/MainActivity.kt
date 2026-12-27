package ru.vrngmu.lko

import android.os.Bundle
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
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
                    LoginScreen(uiState = uiState, onLoginClick = viewModel::loginAndLoadData,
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
                Cabinet(notices, notifications, viewModel::refreshNotifications) { route, open ->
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
                                onLogoutClick = viewModel::logout
                            )
                        }
                    }
                }
            }
        }
    }
}
