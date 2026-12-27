package ru.vrngmu.lko

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxSize
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import ru.vrngmu.lko.ui.screens.*
import ru.vrngmu.lko.ui.theme.VrngmuLkoTheme
import ru.vrngmu.lko.ui.viewmodel.MainViewModel
import ru.vrngmu.lko.ui.viewmodel.UiState
import coil.Coil
import coil.ImageLoader

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Request the fastest compatible mode without switching resolution.
        @Suppress("DEPRECATION")
        val screen = windowManager.defaultDisplay
        val mode = screen.mode
        val hz = screen.supportedModes.filter {
            it.physicalWidth == mode.physicalWidth && it.physicalHeight == mode.physicalHeight
        }.maxOfOrNull { it.refreshRate } ?: mode.refreshRate
        window.attributes = window.attributes.apply { preferredRefreshRate = hz }
        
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

                val navController = rememberNavController()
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

                val navBackStackEntry by navController.currentBackStackEntryAsState()
                val currentRoute = navBackStackEntry?.destination?.route

                val failed by viewModel.failedSections.collectAsState()
                val notices = listOfNotNull(
                    if (viewModel.networkClient.http) "HTTP · Соединение без шифрования" else null,
                    if (failed.isNotEmpty()) "Не удалось загрузить: ${failed.joinToString()}." else null
                )
                fun open(route: String) {
                    if (route == currentRoute) return
                    if (route == "schedule") {
                        navController.popBackStack("schedule", false)
                    } else if (route == "dashboard" && currentRoute != "schedule") {
                        navController.popBackStack("dashboard", false)
                    } else {
                        navController.navigate(route) { launchSingleTop = true }
                    }
                }
                Cabinet(currentRoute, notices, notifications, viewModel::refreshNotifications, ::open) {
                    NavHost(
                        navController = navController,
                        startDestination = "schedule",
                        modifier = Modifier.fillMaxSize(),
                        enterTransition = { fadeIn(tween(230)) + slideInVertically(tween(300)) { it / 22 } },
                        exitTransition = { fadeOut(tween(135)) + scaleOut(tween(160), targetScale = .97f) }
                    ) {
                        composable("dashboard") {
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

                        composable("grades") {
                            GradesScreen(semesterGrades = semesterGrades)
                        }

                        composable("schedule") {
                            ScheduleScreen(viewModel.timetable, userProfile?.group.orEmpty(), viewModel::logout)
                        }

                        composable("services") {
                            ServicesScreen(services = services)
                        }

                        composable("orders") {
                            OrdersScreen(orders) { navController.popBackStack() }
                        }

                        composable("profile") {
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
