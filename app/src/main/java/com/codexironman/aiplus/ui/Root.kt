package com.codexironman.aiplus.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.navigation.NavController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.codexironman.aiplus.AppGraph

@Composable
fun AppRoot() {
    val nav = rememberNavController()
    val request = AppGraph.navRequest
    LaunchedEffect(request) {
        if (request != null) {
            AppGraph.navRequest = null
            nav.navigate(request) {
                popUpTo("main")
                launchSingleTop = true
            }
        }
    }
    NavHost(navController = nav, startDestination = "main") {
        composable("main") { MainScreen(nav) }
        composable("image") { ImageScreen(nav) }
        composable("video") { VideoScreen(nav) }
        composable("gallery") { GalleryScreen(nav) }
        composable("github") { GitHubHomeScreen(nav) }
        composable("repo") { RepoScreen(nav) }
        composable("file") { FileScreen(nav) }
        composable("commit") { CommitScreen(nav) }
        composable("settings") { SettingsScreen(nav) }
        composable("provider/{id}") { e -> ProviderEditScreen(e.arguments?.getString("id") ?: "", nav) }
    }
}

/** Opens a chat on the main screen from anywhere. */
fun NavController.openChat(chatId: String) {
    AppGraph.openChatId = chatId
    navigate("main") {
        popUpTo("main")
        launchSingleTop = true
    }
}
