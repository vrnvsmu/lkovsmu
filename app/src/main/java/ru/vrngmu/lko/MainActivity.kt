package ru.vrngmu.lko

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color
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
                val selectedGroup by viewModel.selectedGroup.collectAsState()
                val scheduleMessage by viewModel.scheduleMessage.collectAsState()
                val userProfile by viewModel.userProfile.collectAsState()
                val semesterGrades by viewModel.semesterGrades.collectAsState()
                val schedule by viewModel.schedule.collectAsState()
                val groupMates by viewModel.groupMates.collectAsState()
                val news by viewModel.news.collectAsState()
                val orders by viewModel.orders.collectAsState()
                val services by viewModel.services.collectAsState()

                val currentMonthIndex by viewModel.currentMonthIndex.collectAsState()
                val currentYear by viewModel.currentYear.collectAsState()

                val navBackStackEntry by navController.currentBackStackEntryAsState()
                val currentRoute = navBackStackEntry?.destination?.route

                val failed by viewModel.failedSections.collectAsState()
                Scaffold(
                    topBar = {
                        val notices = listOfNotNull(
                            if (viewModel.networkClient.http) "HTTP · Соединение без шифрования" else null,
                            if (failed.isNotEmpty()) "Не удалось загрузить: ${failed.joinToString()}." else null
                        )
                        if (notices.isNotEmpty()) {
                            Text(
                                notices.joinToString("\n"),
                                modifier = Modifier.padding(12.dp),
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    },
                    bottomBar = {
                        if (uiState is UiState.Success && currentRoute != "login") {
                            NavigationBar(
                                containerColor = Color.White
                            ) {
                                NavigationBarItem(
                                    selected = currentRoute == "dashboard",
                                    onClick = { navController.navigate("dashboard") { launchSingleTop = true } },
                                    icon = { Text("🏠") },
                                    label = { Text("Главная") }
                                )
                                NavigationBarItem(
                                    selected = currentRoute == "grades",
                                    onClick = { navController.navigate("grades") { launchSingleTop = true } },
                                    icon = { Text("📚") },
                                    label = { Text("Зачётка") }
                                )
                                NavigationBarItem(
                                    selected = currentRoute == "schedule",
                                    onClick = { navController.navigate("schedule") { launchSingleTop = true } },
                                    icon = { Text("📅") },
                                    label = { Text("Расписание") }
                                )
                                NavigationBarItem(
                                    selected = currentRoute == "services",
                                    onClick = { navController.navigate("services") { launchSingleTop = true } },
                                    icon = { Text("📝") },
                                    label = { Text("Услуги") }
                                )
                                NavigationBarItem(
                                    selected = currentRoute == "profile",
                                    onClick = { navController.navigate("profile") { launchSingleTop = true } },
                                    icon = { Text("👤") },
                                    label = { Text("Профиль") }
                                )
                            }
                        }
                    }
                ) { innerPadding ->
                    NavHost(
                        navController = navController,
                        startDestination = "dashboard",
                        modifier = Modifier.padding(innerPadding)
                    ) {
                        composable("dashboard") {
                            DashboardScreen(
                                userProfile = userProfile,
                                news = news,
                                groupMates = groupMates,
                                onOpenGrades = { navController.navigate("grades") { launchSingleTop = true } },
                                onOpenSchedule = { navController.navigate("schedule") { launchSingleTop = true } },
                                onOpenServices = { navController.navigate("services") { launchSingleTop = true } },
                                onOpenOrders = { navController.navigate("orders") { launchSingleTop = true } }
                            )
                        }

                        composable("grades") {
                            GradesScreen(semesterGrades = semesterGrades)
                        }

                        composable("schedule") {
                            ScheduleScreen(
                                schedule = schedule,
                                selectedGroup = selectedGroup,
                                scheduleMessage = scheduleMessage,
                                currentMonthIndex = currentMonthIndex,
                                currentYear = currentYear,
                                onNextMonth = { group -> viewModel.nextMonth(group) },
                                onPrevMonth = { group -> viewModel.prevMonth(group) },
                                onGroupSelected = { group -> viewModel.loadLiveSchedule(group) }
                            )
                        }

                        composable("services") {
                            ServicesScreen(services = services)
                        }

                        composable("orders") {
                            OrdersScreen(orders = orders)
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
