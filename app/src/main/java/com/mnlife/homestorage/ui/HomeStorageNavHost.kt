package com.mnlife.homestorage.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.mnlife.homestorage.data.AccountStore
import com.mnlife.homestorage.ui.accounts.AccountEditScreen
import com.mnlife.homestorage.ui.accounts.AccountsScreen
import com.mnlife.homestorage.ui.browser.BrowserScreen
import com.mnlife.homestorage.ui.companions.CompanionsScreen

object Routes {
    const val ACCOUNTS = "accounts"
    const val COMPANIONS = "companions"
    const val BROWSE = "browse/{accountId}"
    const val EDIT = "edit?accountId={accountId}"

    fun browse(accountId: String) = "browse/$accountId"
    fun edit(accountId: String?) = if (accountId == null) "edit" else "edit?accountId=$accountId"
}

@Composable
fun HomeStorageNavHost(store: AccountStore) {
    val navController = rememberNavController()

    NavHost(navController = navController, startDestination = Routes.ACCOUNTS) {
        composable(Routes.ACCOUNTS) {
            AccountsScreen(
                store = store,
                onOpenAccount = { id -> navController.navigate(Routes.browse(id)) },
                onEditAccount = { id -> navController.navigate(Routes.edit(id)) },
                onOpenCompanions = { navController.navigate(Routes.COMPANIONS) },
            )
        }
        composable(
            route = Routes.EDIT,
            arguments = listOf(
                navArgument("accountId") {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                },
            ),
        ) { backStackEntry ->
            val accountId = backStackEntry.arguments?.getString("accountId")
            AccountEditScreen(
                store = store,
                accountId = accountId,
                onDone = { navController.popBackStack() },
            )
        }
        composable(
            route = Routes.BROWSE,
            arguments = listOf(navArgument("accountId") { type = NavType.StringType }),
        ) { backStackEntry ->
            val accountId = backStackEntry.arguments?.getString("accountId")
            val accounts by store.accounts.collectAsState()
            val account = accounts.firstOrNull { it.id == accountId }
            if (account == null) {
                // Account was removed; go back.
                navController.popBackStack()
            } else {
                BrowserScreen(
                    account = account,
                    onBack = { navController.popBackStack() },
                )
            }
        }
        composable(Routes.COMPANIONS) {
            CompanionsScreen(onBack = { navController.popBackStack() })
        }
    }
}
