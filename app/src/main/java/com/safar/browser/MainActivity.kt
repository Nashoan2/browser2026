package com.safar.browser

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.safar.browser.data.ItemsListType
import com.safar.browser.ui.BrowserScreen
import com.safar.browser.ui.BrowserViewModel
import com.safar.browser.ui.ItemsScreen
import com.safar.browser.ui.PasswordsScreen
import com.safar.browser.ui.SettingsScreen
import com.safar.browser.ui.theme.SafarTheme
import kotlinx.serialization.Serializable

@Serializable
data object BrowserRoute

@Serializable
data class ItemsRoute(val listType: ItemsListType)

@Serializable
data object SettingsRoute

@Serializable
data object PasswordsRoute

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val viewModel: BrowserViewModel = viewModel()
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()
            val navController = rememberNavController()

            SafarTheme(themeMode = uiState.themeMode) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    NavHost(
                        navController = navController,
                        startDestination = BrowserRoute
                    ) {
                        composable<BrowserRoute> {
                            BrowserScreen(
                                viewModel = viewModel,
                                onOpenItems = { type ->
                                    navController.navigate(ItemsRoute(type))
                                },
                                onOpenSettings = {
                                    navController.navigate(SettingsRoute)
                                },
                                onOpenPasswords = {
                                    navController.navigate(PasswordsRoute)
                                }
                            )
                        }

                        composable<ItemsRoute> { backStackEntry ->
                            val route = backStackEntry.toRoute<ItemsRoute>()
                            val (titleRes, listItems, canClear) = when (route.listType) {
                                ItemsListType.BOOKMARKS ->
                                    Triple(R.string.bookmarks_title, uiState.bookmarks, false)
                                ItemsListType.HISTORY ->
                                    Triple(R.string.history_title, uiState.history, true)
                                ItemsListType.SAVED_PAGES ->
                                    Triple(R.string.saved_pages_title, uiState.savedPages, false)
                            }
                            ItemsScreen(
                                title = stringResource(titleRes),
                                items = listItems,
                                canClear = canClear,
                                onBack = { navController.popBackStack() },
                                onOpenItem = { item ->
                                    navController.popBackStack()
                                    if (route.listType == ItemsListType.SAVED_PAGES) {
                                        viewModel.openSavedItem(item)
                                    } else {
                                        viewModel.navigate(item.url)
                                    }
                                },
                                onOpenItemInNewTab = { item ->
                                    navController.popBackStack()
                                    if (route.listType == ItemsListType.SAVED_PAGES) {
                                        viewModel.openSavedItem(item, inNewTab = true, isPrivate = false)
                                    } else {
                                        viewModel.createTab(isPrivate = false, url = item.url)
                                    }
                                },
                                onOpenItemInPrivateTab = { item ->
                                    navController.popBackStack()
                                    if (route.listType == ItemsListType.SAVED_PAGES) {
                                        viewModel.openSavedItem(item, inNewTab = true, isPrivate = true)
                                    } else {
                                        viewModel.createTab(isPrivate = true, url = item.url)
                                    }
                                },
                                onCopyUrl = viewModel::notifyLinkCopied,
                                onDeleteAt = { index ->
                                    when (route.listType) {
                                        ItemsListType.BOOKMARKS -> viewModel.deleteBookmarkAt(index)
                                        ItemsListType.HISTORY -> viewModel.deleteHistoryAt(index)
                                        ItemsListType.SAVED_PAGES -> viewModel.deleteSavedPageAt(index)
                                    }
                                },
                                onClearAll = {
                                    if (route.listType == ItemsListType.HISTORY) {
                                        viewModel.clearHistory(showSnackbar = false)
                                    }
                                }
                            )
                        }

                        composable<SettingsRoute> {
                            SettingsScreen(
                                searchEngine = uiState.searchEngine,
                                addressAtBottom = uiState.addressAtBottom,
                                themeMode = uiState.themeMode,
                                savedCredentialsCount = uiState.savedCredentials.size,
                                onBack = { navController.popBackStack() },
                                onOpenPasswords = {
                                    navController.navigate(PasswordsRoute)
                                },
                                onSearchEngineSelected = viewModel::setSearchEngine,
                                onAddressPositionSelected = viewModel::setAddressAtBottom,
                                onThemeModeSelected = viewModel::setThemeMode,
                                onClearHistory = { viewModel.clearHistory(showSnackbar = true) },
                                onExportBackup = viewModel::exportBackupToUri,
                                onParseBackup = viewModel::parseBackupFromUri,
                                onApplyBackup = viewModel::applyBackup
                            )
                        }

                        composable<PasswordsRoute> {
                            PasswordsScreen(
                                credentials = uiState.savedCredentials,
                                personalProfile = uiState.personalProfile,
                                savePasswordsEnabled = uiState.savePasswordsEnabled,
                                onBack = { navController.popBackStack() },
                                onSavePasswordsToggle = viewModel::setSavePasswordsEnabled,
                                onOpenAndLogin = { credential ->
                                    navController.popBackStack(BrowserRoute, inclusive = false)
                                    viewModel.openAndLoginWithCredential(credential)
                                },
                                onAddManualCredential = viewModel::addManualCredential,
                                onDeleteCredential = viewModel::deleteCredential,
                                onClearAllCredentials = viewModel::clearAllCredentials,
                                onSavePersonalProfile = viewModel::savePersonalProfile
                            )
                        }
                    }
                }
            }
        }
    }
}
