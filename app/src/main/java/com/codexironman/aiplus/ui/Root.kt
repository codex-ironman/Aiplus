@file:OptIn(ExperimentalLayoutApi::class)

package com.codexironman.aiplus.ui

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.codexironman.aiplus.AppGraph

private data class TabDef(val route: String, val label: String, val icon: ImageVector)

@Composable
fun AppRoot() {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val tabs = remember {
        listOf(
            TabDef("chats", "Chat", Icons.Filled.Chat),
            TabDef("image", "Image", Icons.Filled.Brush),
            TabDef("video", "Video", Icons.Filled.Movie),
            TabDef("github", "GitHub", Icons.Filled.Code),
            TabDef("settings", "Settings", Icons.Filled.Settings),
        )
    }

    val request = AppGraph.navRequest
    LaunchedEffect(request) {
        if (request != null) {
            AppGraph.navRequest = null
            nav.navigate(request)
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (tabs.any { it.route == route }) {
                NavigationBar {
                    tabs.forEach { t ->
                        NavigationBarItem(
                            selected = route == t.route,
                            onClick = {
                                if (route != t.route) {
                                    nav.navigate(t.route) {
                                        popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                }
                            },
                            icon = { Icon(t.icon, t.label) },
                            label = { Text(t.label) },
                        )
                    }
                }
            }
        },
    ) { pad ->
        NavHost(
            navController = nav,
            startDestination = "chats",
            modifier = Modifier.padding(pad).consumeWindowInsets(pad),
        ) {
            composable("chats") { ChatListScreen(nav) }
            composable("chat/{id}") { e -> ChatScreen(e.arguments?.getString("id") ?: "", nav) }
            composable("image") { ImageStudioScreen(nav) }
            composable("video") { VideoStudioScreen(nav) }
            composable("gallery") { GalleryScreen(nav) }
            composable("github") { GitHubHomeScreen(nav) }
            composable("repo") { RepoScreen(nav) }
            composable("file") { FileScreen(nav) }
            composable("commit") { CommitScreen(nav) }
            composable("settings") { SettingsScreen(nav) }
            composable("provider/{id}") { e -> ProviderEditScreen(e.arguments?.getString("id") ?: "", nav) }
        }
    }
}
