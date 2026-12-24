package com.tonmeister.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.tonmeister.ui.nav.TopDestination
import com.tonmeister.ui.theme.TonmeisterTheme

@Composable
fun TonmeisterRoot() = TonmeisterTheme {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    Scaffold(bottomBar = {
        NavigationBar {
            TopDestination.entries.forEach { d ->
                NavigationBarItem(
                    selected = entry?.destination?.route == d.route,
                    onClick = {
                        nav.navigate(d.route) {
                            popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                    icon = { Icon(d.icon, contentDescription = null) },
                    label = { Text(stringResource(d.label), maxLines = 1) },
                )
            }
        }
    }) { padding ->
        NavHost(nav, TopDestination.HOME.route, Modifier.padding(padding)) {
            TopDestination.entries.forEach { d ->
                composable(d.route) {
                    Box(Modifier.fillMaxSize(), Alignment.Center) { Text(stringResource(R.string.not_available_yet)) }
                }
            }
        }
    }
}
