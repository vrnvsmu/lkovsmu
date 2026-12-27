package ru.vrngmu.lko

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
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
        
        // Настраиваем Coil глобально для прохождения авторизации при загрузке аватарок и фото новостей
        val imageLoader = ImageLoader.Builder(this)
            .okHttpClient { viewModel.networkClient.client }
            .build()
        Coil.setImageLoader(imageLoader)

        setContent {
            VrngmuLkoTheme {
                val navController = rememberNavController()
                val uiState by viewModel.uiState.collectAsState()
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

                Scaffold(
                    bottomBar = {
                        if (uiState is UiState.Success && currentRoute != "login") {
                            NavigationBar(
                                containerColor = Color.White
                            ) {
                                NavigationBarItem(
                                    selected = currentRoute == "dashboard",
                                    onClick = { navController.navigate("dashboard") },
                                    icon = { Text("🏠") },
                                    label = { Text("Главная") }
                                )
                                NavigationBarItem(
                                    selected = currentRoute == "grades",
                                    onClick = { navController.navigate("grades") },
                                    icon = { Text("📚") },
                                    label = { Text("Зачётка") }
                                )
                                NavigationBarItem(
                                    selected = currentRoute == "schedule",
                                    onClick = { navController.navigate("schedule") },
                                    icon = { Text("📅") },
                                    label = { Text("Расписание") }
                                )
                                NavigationBarItem(
                                    selected = currentRoute == "services",
                                    onClick = { navController.navigate("services") },
                                    icon = { Text("📝") },
                                    label = { Text("Услуги") }
                                )
                                NavigationBarItem(
                                    selected = currentRoute == "profile",
                                    onClick = { navController.navigate("profile") },
                                    icon = { Text("👤") },
                                    label = { Text("Профиль") }
                                )
                            }
                        }
                    }
                ) { innerPadding ->
                    NavHost(
                        navController = navController,
                        startDestination = "login",
                        modifier = Modifier.padding(innerPadding)
                    ) {
                        composable("login") {
                            LoginScreen(
                                uiState = uiState,
                                onLoginClick = { email, password ->
                                    viewModel.loginAndLoadData(email, password)
                                }
                            )

                            LaunchedEffect(uiState) {
                                if (uiState is UiState.Success) {
                                    navController.navigate("dashboard") {
                                        popUpTo("login") { inclusive = true }
                                    }
                                }
                            }
                        }

                        composable("dashboard") {
                            DashboardScreen(
                                userProfile = userProfile,
                                news = news,
                                groupMates = groupMates,
                                onOpenGrades = { navController.navigate("grades") },
                                onOpenSchedule = { navController.navigate("schedule") },
                                onOpenGroup = { /* Переключение на группу */ },
                                onOpenServices = { navController.navigate("services") },
                                onOpenOrders = { navController.navigate("orders") }
                            )
                        }

                        composable("grades") {
                            GradesScreen(semesterGrades = semesterGrades)
                        }

                        composable("schedule") {
                            ScheduleScreen(
                                schedule = schedule,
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
                                onLogoutClick = {
                                    navController.navigate("login") {
                                        popUpTo(0) { inclusive = true }
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}
