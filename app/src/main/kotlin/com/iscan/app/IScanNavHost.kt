package com.iscan.app

import androidx.compose.runtime.Composable
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.rememberNavController
import com.iscan.feature.library.LibraryRoute
import com.iscan.feature.library.libraryScreen

@Composable
fun IScanNavHost() {
    NavHost(navController = rememberNavController(), startDestination = LibraryRoute) {
        libraryScreen()
    }
}
