package com.safar.browser.ui

import android.app.Activity
import android.app.DownloadManager
import android.content.Intent
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.safar.browser.R
import com.safar.browser.data.AppThemeMode
import com.safar.browser.data.BrowserTabState
import com.safar.browser.data.ItemsListType
import com.safar.browser.data.QuickAccessItem
import kotlinx.coroutines.delay

@Composable
fun BrowserScreen(
    viewModel: BrowserViewModel,
    onOpenItems: (ItemsListType) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenPasswords: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val focusManager = LocalFocusManager.current
    val snackbarHostState = remember { SnackbarHostState() }

    var showTabsSheet by remember { mutableStateOf(false) }
    var showMainMenuSheet by remember { mutableStateOf(false) }
    var showPageActionsSheet by remember { mutableStateOf(false) }
    var showSiteInfoDialog by remember { mutableStateOf(false) }
    var showAddShortcutDialog by remember { mutableStateOf(false) }
    var showAddPageToDialog by remember { mutableStateOf(false) }
    var showAdBlockerDialog by remember { mutableStateOf(false) }
    var showTextSizeDialog by remember { mutableStateOf(false) }
    var showZoomDialog by remember { mutableStateOf(false) }
    var showAddonsDialog by remember { mutableStateOf(false) }
    var showSaveManualCredDialog by remember { mutableStateOf(false) }
    val pendingSslPrompts = remember { mutableStateListOf<SslPromptRequest>() }
    val tabThumbnails = remember { mutableStateMapOf<String, ImageBitmap>() }
    var longPressedLinkUrl by remember { mutableStateOf<String?>(null) }
    var longPressedShortcut by remember { mutableStateOf<QuickAccessItem?>(null) }

    val lifecycleOwner = LocalLifecycleOwner.current
    val webViewPool = remember(context) {
        WebViewPool(
            context = context,
            isAdBlockEnabled = { viewModel.uiState.value.adBlockEnabled },
            isDesktopMode = { viewModel.uiState.value.desktopMode },
            currentTextZoom = { viewModel.uiState.value.textZoomPercent },
            isPrivateTab = { tabId ->
                viewModel.uiState.value.tabs.firstOrNull { it.id == tabId }?.isPrivate == true
            },
            isSavePasswordsEnabled = { viewModel.uiState.value.savePasswordsEnabled },
            getCredentialForUrl = viewModel::getCredentialToPopulate,
            onCredentialPopulated = viewModel::onCredentialPopulated,
            onProgressChanged = viewModel::onWebProgressChanged,
            onPageStarted = viewModel::onWebPageStarted,
            onPageFinished = viewModel::onWebPageFinished,
            onTitleReceived = viewModel::onWebTitleReceived,
            onHistoryUpdated = viewModel::onWebNavigationHistoryUpdated,
            onCannotGoBack = viewModel::onWebCannotGoBack,
            onMainFrameError = viewModel::onWebMainFrameError,
            onOpenLinkError = viewModel::onOpenLinkError,
            onMessageRes = viewModel::notifyMessage,
            onSslError = { prompt ->
                pendingSslPrompts.add(prompt)
            },
            onLinkLongPress = { url -> longPressedLinkUrl = url },
            onCreateNewTabForWindow = viewModel::createTabForNewWindow,
            onCredentialsSubmitted = viewModel::onWebCredentialsSubmitted,
            onThumbnailUpdated = { tabId, bitmap -> tabThumbnails[tabId] = bitmap },
            onThumbnailRemoved = { tabId -> tabThumbnails.remove(tabId) },
            onWebArchiveSaved = viewModel::onWebArchiveSaved
        )
    }

    DisposableEffect(lifecycleOwner, webViewPool) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                webViewPool.flushCookiesAsync()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            pendingSslPrompts.forEach { runCatching { it.handler.cancel() } }
            pendingSslPrompts.clear()
            webViewPool.destroyAll()
        }
    }

    LaunchedEffect(viewModel, webViewPool) {
        viewModel.webViewActions.collect { action ->
            webViewPool.handleAction(action, viewModel.uiState.value.desktopMode)
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.snackbarMessages.collect { message ->
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(
                message = message,
                duration = SnackbarDuration.Short
            )
        }
    }

    val currentTab = state.currentTab
    val activeTabIds = remember(state.tabs) { state.tabs.map { it.id }.toSet() }
    LaunchedEffect(activeTabIds) {
        val stale = pendingSslPrompts.filter { it.tabId !in activeTabIds }
        if (stale.isNotEmpty()) {
            pendingSslPrompts.removeAll(stale.toSet())
            stale.forEach { runCatching { it.handler.cancel() } }
        }
    }
    LaunchedEffect(currentTab?.id, state.isInitializing) {
        if (currentTab != null && !state.isInitializing) {
            if (currentTab.url.isEmpty()) {
                delay(200)
            }
            webViewPool.warmUp(currentTab.id, state.desktopMode)
        }
    }

    BackHandler(
        enabled = showTabsSheet ||
            showMainMenuSheet ||
            state.showFindBar ||
            state.isEditingQuickAccess ||
            (currentTab != null && currentTab.url.isNotEmpty())
    ) {
        when {
            showTabsSheet -> showTabsSheet = false
            showMainMenuSheet -> showMainMenuSheet = false
            state.showFindBar -> viewModel.hideFindBar()
            state.isEditingQuickAccess -> viewModel.toggleEditQuickAccess()
            else -> viewModel.goBack()
        }
    }

    val isDark = when (state.themeMode) {
        AppThemeMode.SYSTEM -> isSystemInDarkTheme()
        AppThemeMode.LIGHT -> false
        AppThemeMode.DARK -> true
    }

    if (state.isInitializing || currentTab == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator()
        }
        return
    }

    Box(modifier = Modifier.fillMaxSize()) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) }
    ) { _ ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .imePadding()
        ) {
            if (!state.addressAtBottom) {
                AddressBar(
                    tab = currentTab,
                    addressInput = state.addressInput,
                    onAddressChange = viewModel::onAddressInputChanged,
                    onAddressFocusChanged = viewModel::setAddressBarFocused,
                    onSubmit = {
                        focusManager.clearFocus()
                        viewModel.navigate()
                    },
                    onClear = { viewModel.onAddressInputChanged("") },
                    onReloadOrStop = viewModel::reloadOrStop,
                    onSiteInfo = { showSiteInfoDialog = true },
                    onPageActions = { showPageActionsSheet = true }
                )
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                if (currentTab.url.isEmpty()) {
                    HomeStartPage(
                        quickAccessItems = state.quickAccessItems,
                        isEditing = state.isEditingQuickAccess,
                        onToggleEdit = {
                            if (state.isEditingQuickAccess) {
                                viewModel.persistQuickAccessOrder()
                            }
                            viewModel.toggleEditQuickAccess()
                        },
                        onNavigateUrl = { url ->
                            focusManager.clearFocus()
                            viewModel.navigate(url)
                        },
                        onLongPressShortcut = { shortcut -> longPressedShortcut = shortcut },
                        onMoveShortcut = viewModel::moveQuickAccessItem,
                        onPersistOrder = viewModel::persistQuickAccessOrder,
                        onRemoveShortcut = viewModel::removeQuickAccessItem,
                        onAddShortcutClick = { showAddShortcutDialog = true }
                    )
                } else {
                    AndroidView(
                        factory = { ctx ->
                            FrameLayout(ctx).also { container ->
                                webViewPool.attachToContainer(
                                    container = container,
                                    tabId = currentTab.id,
                                    desktopMode = state.desktopMode,
                                    urlToRestore = currentTab.url,
                                    offlineArchivePath = currentTab.offlineArchivePath,
                                    titleToRestore = currentTab.title
                                )
                            }
                        },
                        update = { container ->
                            webViewPool.attachToContainer(
                                container = container,
                                tabId = currentTab.id,
                                desktopMode = state.desktopMode,
                                urlToRestore = currentTab.url,
                                offlineArchivePath = currentTab.offlineArchivePath,
                                titleToRestore = currentTab.title
                            )
                        },
                        onRelease = { container ->
                            webViewPool.pauseContainer(container)
                        },
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("browser_webview")
                    )
                }

                if (currentTab.loading && currentTab.progress in 1..99) {
                    LinearProgressIndicator(
                        progress = { currentTab.progress / 100f },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.5.dp)
                            .align(Alignment.TopCenter)
                    )
                }

                if (state.showFindBar) {
                    FindInPageBar(
                        query = state.findQuery,
                        onQueryChanged = viewModel::onFindQueryChanged,
                        onFindPrevious = { viewModel.runFind(forward = false) },
                        onFindNext = { viewModel.runFind(forward = true) },
                        onClose = viewModel::hideFindBar,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                    )
                }

                val activeSavePrompt = state.pendingSavePrompt
                androidx.compose.animation.AnimatedVisibility(
                    visible = activeSavePrompt != null,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    if (activeSavePrompt != null) {
                        SaveCredentialPromptCard(
                            prompt = activeSavePrompt,
                            onSave = viewModel::confirmSavePendingCredential,
                            onDismiss = viewModel::dismissSavePendingCredential
                        )
                    }
                }
            }

            if (state.addressAtBottom) {
                AddressBar(
                    tab = currentTab,
                    addressInput = state.addressInput,
                    onAddressChange = viewModel::onAddressInputChanged,
                    onAddressFocusChanged = viewModel::setAddressBarFocused,
                    onSubmit = {
                        focusManager.clearFocus()
                        viewModel.navigate()
                    },
                    onClear = { viewModel.onAddressInputChanged("") },
                    onReloadOrStop = viewModel::reloadOrStop,
                    onSiteInfo = { showSiteInfoDialog = true },
                    onPageActions = { showPageActionsSheet = true }
                )
            }

            BrowserBottomBar(
                tabCount = state.tabs.size,
                canGoBack = currentTab.url.isNotEmpty(),
                canGoForward = currentTab.canGoForward,
                onBack = viewModel::goBack,
                onForward = viewModel::goForward,
                onHome = viewModel::goHome,
                onBookmarks = { onOpenItems(ItemsListType.BOOKMARKS) },
                onTabs = {
                    focusManager.clearFocus()
                    if (currentTab.url.isNotEmpty()) {
                        webViewPool.captureThumbnail(currentTab.id)
                    }
                    showTabsSheet = true
                },
                onMenu = { showMainMenuSheet = true }
            )
        }
    }

    AnimatedVisibility(
        visible = showTabsSheet,
        enter = fadeIn(),
        exit = fadeOut()
    ) {
        TabsOverviewOverlay(
            tabs = state.tabs,
            activeIndex = state.activeIndex,
            thumbnails = tabThumbnails,
            onDismiss = { showTabsSheet = false },
            onSelectTab = viewModel::selectTab,
            onCloseTab = viewModel::closeTab,
            onNewTab = { isPrivate -> viewModel.createTab(isPrivate = isPrivate) },
            onCloseAllTabs = viewModel::closeAllTabs
        )
    }

    AnimatedVisibility(
        visible = showMainMenuSheet,
        enter = fadeIn(),
        exit = fadeOut()
    ) {
        MainMenuPopup(
            hasActivePage = currentTab.url.isNotEmpty(),
            isDark = isDark,
            desktopMode = state.desktopMode,
            adBlockEnabled = state.adBlockEnabled,
            onDismiss = { showMainMenuSheet = false },
            onDownloads = {
                try {
                    context.startActivity(Intent(DownloadManager.ACTION_VIEW_DOWNLOADS))
                } catch (_: Exception) {
                    viewModel.notifyMessage(R.string.msg_downloads_unavailable)
                }
            },
            onPreviousPages = { onOpenItems(ItemsListType.HISTORY) },
            onSavedPages = { onOpenItems(ItemsListType.SAVED_PAGES) },
            onAddPageTo = { showAddPageToDialog = true },
            onShare = {
                val url = currentTab.url
                if (url.isNotEmpty()) {
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, url)
                    }
                    runCatching { context.startActivity(Intent.createChooser(shareIntent, null)) }
                }
            },
            onToggleTheme = {
                viewModel.setThemeMode(if (isDark) AppThemeMode.LIGHT else AppThemeMode.DARK)
            },
            onAdBlockers = { showAdBlockerDialog = true },
            onFindOnPage = viewModel::showFindBar,
            onToggleDesktop = { viewModel.toggleDesktopMode(!state.desktopMode) },
            onTextSize = { showTextSizeDialog = true },
            onZoom = { showZoomDialog = true },
            onAddons = { showAddonsDialog = true },
            onCloseBrowser = {
                (context as? Activity)?.finishAffinity()
            },
            onPrintPdf = viewModel::printCurrentPage,
            onSettings = onOpenSettings
        )
    }
    }

    if (showPageActionsSheet) {
        PageActionsBottomSheet(
            desktopMode = state.desktopMode,
            onDismiss = { showPageActionsSheet = false },
            onAddBookmark = viewModel::addBookmark,
            onSavePage = viewModel::savePage,
            onSaveCredentials = { showSaveManualCredDialog = true },
            onFindInPage = viewModel::showFindBar,
            onToggleDesktop = viewModel::toggleDesktopMode,
            onCopyLink = {
                val url = currentTab.url
                if (url.isNotEmpty()) {
                    clipboardManager.setText(AnnotatedString(url))
                    viewModel.notifyLinkCopied()
                }
            },
            onShareLink = {
                val url = currentTab.url
                if (url.isNotEmpty()) {
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, url)
                    }
                    runCatching { context.startActivity(Intent.createChooser(shareIntent, null)) }
                }
            }
        )
    }

    if (showSaveManualCredDialog) {
        AddCredentialDialog(
            initialSiteName = currentTab.title,
            initialUrl = currentTab.url,
            onDismiss = { showSaveManualCredDialog = false },
            onAdd = { siteName, url, username, password ->
                showSaveManualCredDialog = false
                viewModel.addManualCredential(siteName, url, username, password)
            }
        )
    }

    if (showSiteInfoDialog) {
        SiteInfoDialog(
            url = currentTab.url,
            onDismiss = { showSiteInfoDialog = false }
        )
    }

    if (showAddShortcutDialog) {
        AddQuickAccessDialog(
            onDismiss = { showAddShortcutDialog = false },
            onAdd = { title, url ->
                showAddShortcutDialog = false
                viewModel.addQuickAccessItem(title, url)
            }
        )
    }

    if (showAddPageToDialog) {
        AddPageToDialog(
            onDismiss = { showAddPageToDialog = false },
            onAddBookmark = viewModel::addBookmark,
            onSavePage = viewModel::savePage,
            onAddToQuickAccess = viewModel::addCurrentPageToQuickAccess
        )
    }

    if (showAdBlockerDialog) {
        AdBlockerDialog(
            enabled = state.adBlockEnabled,
            onDismiss = { showAdBlockerDialog = false },
            onToggle = viewModel::setAdBlockEnabled
        )
    }

    if (showTextSizeDialog) {
        TextSizeDialog(
            percent = state.textZoomPercent,
            onDismiss = { showTextSizeDialog = false },
            onPercentChange = viewModel::setTextZoomPercent
        )
    }

    if (showZoomDialog) {
        ZoomDialog(
            onDismiss = { showZoomDialog = false },
            onZoomIn = { viewModel.zoomCurrentPage(zoomIn = true) },
            onZoomOut = { viewModel.zoomCurrentPage(zoomIn = false) },
            onResetTextZoom = { viewModel.setTextZoomPercent(100) }
        )
    }

    if (showAddonsDialog) {
        AddonsDialog(
            hasActivePage = currentTab.url.isNotEmpty(),
            adBlockEnabled = state.adBlockEnabled,
            onDismiss = { showAddonsDialog = false },
            onNewTab = { viewModel.createTab(isPrivate = false) },
            onNewPrivateTab = { viewModel.createTab(isPrivate = true) },
            onOpenPasswords = onOpenPasswords,
            onCopyLink = {
                val url = currentTab.url
                if (url.isNotEmpty()) {
                    clipboardManager.setText(AnnotatedString(url))
                    viewModel.notifyLinkCopied()
                }
            },
            onOpenAdBlocker = { showAdBlockerDialog = true }
        )
    }

    pendingSslPrompts.firstOrNull()?.let { sslPrompt ->
        AlertDialog(
            onDismissRequest = {
                pendingSslPrompts.remove(sslPrompt)
                sslPrompt.handler.cancel()
                val sameHost = pendingSslPrompts.filter {
                    it.host == sslPrompt.host && it.fingerprint == sslPrompt.fingerprint
                }
                pendingSslPrompts.removeAll(sameHost.toSet())
                sameHost.forEach { it.handler.cancel() }
            },
            title = { Text(stringResource(R.string.ssl_warning_title)) },
            text = {
                Text(
                    text = stringResource(
                        R.string.ssl_warning_body,
                        sslPrompt.url,
                        stringResource(sslPrompt.reasonResId)
                    )
                )
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        pendingSslPrompts.remove(sslPrompt)
                        webViewPool.approveSslPrompt(sslPrompt)
                        val sameHost = pendingSslPrompts.filter {
                            it.host == sslPrompt.host && it.fingerprint == sslPrompt.fingerprint
                        }
                        pendingSslPrompts.removeAll(sameHost.toSet())
                        sameHost.forEach { it.handler.proceed() }
                    },
                    modifier = Modifier.testTag("ssl_proceed_button")
                ) {
                    Text(stringResource(R.string.ssl_proceed_anyway))
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingSslPrompts.remove(sslPrompt)
                        sslPrompt.handler.cancel()
                        val sameHost = pendingSslPrompts.filter {
                            it.host == sslPrompt.host && it.fingerprint == sslPrompt.fingerprint
                        }
                        pendingSslPrompts.removeAll(sameHost.toSet())
                        sameHost.forEach { it.handler.cancel() }
                    },
                    modifier = Modifier.testTag("ssl_cancel_button")
                ) {
                    Text(stringResource(R.string.ssl_back_to_safety))
                }
            }
        )
    }

    longPressedLinkUrl?.let { targetUrl ->
        LinkContextMenuDialog(
            url = targetUrl,
            onDismiss = { longPressedLinkUrl = null },
            onOpenInNewTab = {
                if (currentTab.url.isNotEmpty()) webViewPool.captureThumbnail(currentTab.id)
                viewModel.createTab(isPrivate = false, url = targetUrl)
            },
            onOpenInPrivateTab = {
                if (currentTab.url.isNotEmpty()) webViewPool.captureThumbnail(currentTab.id)
                viewModel.createTab(isPrivate = true, url = targetUrl)
            },
            onCopyLink = {
                clipboardManager.setText(AnnotatedString(targetUrl))
                viewModel.notifyLinkCopied()
            },
            onShareLink = {
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, targetUrl)
                }
                runCatching { context.startActivity(Intent.createChooser(shareIntent, null)) }
            }
        )
    }

    longPressedShortcut?.let { shortcut ->
        LinkContextMenuDialog(
            url = shortcut.url,
            onDismiss = { longPressedShortcut = null },
            onOpenInNewTab = { viewModel.createTab(isPrivate = false, url = shortcut.url) },
            onOpenInPrivateTab = { viewModel.createTab(isPrivate = true, url = shortcut.url) },
            onCopyLink = {
                clipboardManager.setText(AnnotatedString(shortcut.url))
                viewModel.notifyLinkCopied()
            },
            onShareLink = {
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, shortcut.url)
                }
                runCatching { context.startActivity(Intent.createChooser(shareIntent, null)) }
            },
            onEditShortcuts = {
                if (!state.isEditingQuickAccess) {
                    viewModel.toggleEditQuickAccess()
                }
            },
            onDeleteShortcut = { viewModel.removeQuickAccessItem(shortcut.id) }
        )
    }
}

@Composable
private fun AddressBar(
    tab: BrowserTabState,
    addressInput: String,
    onAddressChange: (String) -> Unit,
    onAddressFocusChanged: (Boolean) -> Unit,
    onSubmit: () -> Unit,
    onClear: () -> Unit,
    onReloadOrStop: () -> Unit,
    onSiteInfo: () -> Unit,
    onPageActions: () -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }
    val showCenteredIdlePill = tab.url.isEmpty() && addressInput.isEmpty() && !isFocused

    Surface(
        color = MaterialTheme.colorScheme.background
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 8.dp)
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        focusRequester.requestFocus()
                    }
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 8.dp)
                ) {
                    if (!showCenteredIdlePill) {
                        IconButton(
                            onClick = onSiteInfo,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("site_info_button")
                        ) {
                            Icon(
                                imageVector = if (tab.url.startsWith("https://", ignoreCase = true)) {
                                    Icons.Outlined.Lock
                                } else {
                                    Icons.Outlined.Public
                                },
                                contentDescription = stringResource(R.string.cd_site_info),
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }

                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = if (showCenteredIdlePill) 8.dp else 4.dp)
                    ) {
                        if (showCenteredIdlePill) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Search,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(19.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = stringResource(R.string.address_hint),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 15.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        } else if (addressInput.isEmpty()) {
                            Text(
                                text = stringResource(R.string.address_hint),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 14.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            BasicTextField(
                                value = addressInput,
                                onValueChange = onAddressChange,
                                singleLine = true,
                                textStyle = TextStyle(
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontSize = 14.sp
                                ),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Uri,
                                    imeAction = ImeAction.Go,
                                    autoCorrectEnabled = false
                                ),
                                keyboardActions = KeyboardActions(onGo = { onSubmit() }),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(focusRequester)
                                    .onFocusChanged {
                                        isFocused = it.isFocused
                                        onAddressFocusChanged(it.isFocused)
                                    }
                                    .testTag("address_bar_input")
                            )
                        }
                    }

                    if (!showCenteredIdlePill) {
                        if (addressInput.isNotEmpty()) {
                            IconButton(
                                onClick = onClear,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("address_clear_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Close,
                                    contentDescription = stringResource(R.string.cd_clear_text),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        if (tab.url.isNotEmpty()) {
                            IconButton(
                                onClick = onReloadOrStop,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("reload_stop_button")
                            ) {
                                Icon(
                                    imageVector = if (tab.loading) Icons.Outlined.Close else Icons.Outlined.Refresh,
                                    contentDescription = stringResource(
                                        if (tab.loading) R.string.cd_stop else R.string.cd_refresh
                                    ),
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            IconButton(
                                onClick = onPageActions,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("page_actions_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.MoreVert,
                                    contentDescription = stringResource(R.string.cd_page_actions),
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BrowserBottomBar(
    tabCount: Int,
    canGoBack: Boolean,
    canGoForward: Boolean,
    onBack: () -> Unit,
    onForward: () -> Unit,
    onHome: () -> Unit,
    onBookmarks: () -> Unit,
    onTabs: () -> Unit,
    onMenu: () -> Unit
) {
    val activeTint = MaterialTheme.colorScheme.onBackground
    val disabledTint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)

    Surface(
        color = MaterialTheme.colorScheme.background
    ) {
        Row(
            horizontalArrangement = Arrangement.SpaceAround,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 8.dp, vertical = 6.dp)
        ) {
            // 1. Far right in RTL: Back chevron (<)
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("nav_back_button")
            ) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Icon(
                        imageVector = Icons.Outlined.ChevronLeft,
                        contentDescription = stringResource(R.string.cd_back),
                        tint = if (canGoBack) activeTint else disabledTint,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }

            // 2. Second from right: Forward chevron (>)
            IconButton(
                onClick = onForward,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("nav_forward_button")
            ) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Icon(
                        imageVector = Icons.Outlined.ChevronRight,
                        contentDescription = stringResource(R.string.cd_forward),
                        tint = if (canGoForward) activeTint else disabledTint,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }

            // 3. Home
            IconButton(
                onClick = onHome,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("nav_home_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Home,
                    contentDescription = stringResource(R.string.cd_home),
                    tint = activeTint,
                    modifier = Modifier.size(24.dp)
                )
            }

            // 4. Bookmarks star
            IconButton(
                onClick = onBookmarks,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("nav_bookmarks_button")
            ) {
                BookmarksStarIcon(tint = activeTint)
            }

            // 5. Tabs count square
            IconButton(
                onClick = onTabs,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("nav_tabs_button")
            ) {
                TabsCountIcon(count = tabCount, tint = activeTint)
            }

            // 6. Far left in RTL: Menu
            IconButton(
                onClick = onMenu,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("nav_menu_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Menu,
                    contentDescription = stringResource(R.string.cd_menu),
                    tint = activeTint,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
    }
}

private sealed interface QuickAccessCell {
    data class Site(val item: QuickAccessItem) : QuickAccessCell
    data object AddButton : QuickAccessCell
}

@Composable
private fun HomeStartPage(
    quickAccessItems: List<QuickAccessItem>,
    isEditing: Boolean,
    onToggleEdit: () -> Unit,
    onNavigateUrl: (String) -> Unit,
    onLongPressShortcut: (QuickAccessItem) -> Unit,
    onMoveShortcut: (Int, Int) -> Unit,
    onPersistOrder: () -> Unit,
    onRemoveShortcut: (String) -> Unit,
    onAddShortcutClick: () -> Unit
) {
    val cells = remember(quickAccessItems) {
        quickAccessItems.map { QuickAccessCell.Site(it) } + QuickAccessCell.AddButton
    }
    val rows = remember(cells) { cells.chunked(5) }
    val latestItems by rememberUpdatedState(quickAccessItems)
    val itemBounds = remember { mutableStateMapOf<String, Rect>() }
    var draggingItemId by remember { mutableStateOf<String?>(null) }
    var dragOffset by remember { mutableStateOf(Offset.Zero) }
    var selectedEditId by remember(isEditing) { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 18.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = stringResource(R.string.quick_access_title),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 15.sp,
                modifier = Modifier.weight(1f)
            )
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onToggleEdit)
                    .minimumInteractiveComponentSize()
                    .padding(horizontal = 8.dp, vertical = 4.dp)
                    .testTag("quick_access_edit_button")
            ) {
                Text(
                    text = stringResource(
                        if (isEditing) R.string.quick_access_done else R.string.quick_access_edit
                    ),
                    color = MaterialTheme.colorScheme.onBackground,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp
                )
            }
        }

        if (isEditing) {
            Spacer(modifier = Modifier.height(8.dp))
            val selectedIndex = quickAccessItems.indexOfFirst { it.id == selectedEditId }
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                if (selectedIndex in quickAccessItems.indices) {
                    val selectedItem = quickAccessItems[selectedIndex]
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = selectedItem.title,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        // In RTL 5-column row, index-1 is visually to the right, index+1 is visually to the left
                        IconButton(
                            onClick = {
                                if (selectedIndex > 0) {
                                    onMoveShortcut(selectedIndex, selectedIndex - 1)
                                    onPersistOrder()
                                }
                            },
                            enabled = selectedIndex > 0,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("move_shortcut_right_button")
                        ) {
                            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                Icon(
                                    imageVector = Icons.Outlined.ChevronRight,
                                    contentDescription = stringResource(R.string.cd_move_right)
                                )
                            }
                        }
                        IconButton(
                            onClick = {
                                if (selectedIndex < quickAccessItems.lastIndex) {
                                    onMoveShortcut(selectedIndex, selectedIndex + 1)
                                    onPersistOrder()
                                }
                            },
                            enabled = selectedIndex < quickAccessItems.lastIndex,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("move_shortcut_left_button")
                        ) {
                            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                Icon(
                                    imageVector = Icons.Outlined.ChevronLeft,
                                    contentDescription = stringResource(R.string.cd_move_left)
                                )
                            }
                        }
                        IconButton(
                            onClick = {
                                onRemoveShortcut(selectedItem.id)
                                selectedEditId = null
                            },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("delete_selected_shortcut_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Delete,
                                contentDescription = stringResource(R.string.cd_remove_shortcut),
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                } else {
                    Text(
                        text = stringResource(R.string.shortcut_edit_hint),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        rows.forEach { rowCells ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 18.dp)
            ) {
                rowCells.forEach { cell ->
                    when (cell) {
                        is QuickAccessCell.Site -> {
                            val isDragging = draggingItemId == cell.item.id
                            val isSelectedForEdit = isEditing && selectedEditId == cell.item.id
                            QuickAccessTile(
                                item = cell.item,
                                isEditing = isEditing,
                                isSelectedForEdit = isSelectedForEdit,
                                isDragging = isDragging,
                                dragOffset = if (isDragging) dragOffset else Offset.Zero,
                                onBoundsChanged = { rect -> itemBounds[cell.item.id] = rect },
                                onDragStart = {
                                    draggingItemId = cell.item.id
                                    dragOffset = Offset.Zero
                                    selectedEditId = cell.item.id
                                },
                                onDragDelta = { delta ->
                                    dragOffset += delta
                                    val currentBounds = itemBounds[cell.item.id] ?: return@QuickAccessTile
                                    val pointerCenter = currentBounds.center + dragOffset
                                    val targetEntry = itemBounds.entries.firstOrNull { (id, rect) ->
                                        id != cell.item.id && rect.contains(pointerCenter)
                                    }
                                    if (targetEntry != null) {
                                        val fromIdx = latestItems.indexOfFirst { it.id == cell.item.id }
                                        val toIdx = latestItems.indexOfFirst { it.id == targetEntry.key }
                                        if (fromIdx != -1 && toIdx != -1 && fromIdx != toIdx) {
                                            onMoveShortcut(fromIdx, toIdx)
                                            dragOffset += (currentBounds.center - targetEntry.value.center)
                                        }
                                    }
                                },
                                onDragEnd = {
                                    draggingItemId = null
                                    dragOffset = Offset.Zero
                                    onPersistOrder()
                                },
                                onClick = {
                                    if (isEditing) {
                                        selectedEditId = if (selectedEditId == cell.item.id) null else cell.item.id
                                    } else {
                                        onNavigateUrl(cell.item.url)
                                    }
                                },
                                onLongClick = {
                                    if (!isEditing) {
                                        onLongPressShortcut(cell.item)
                                    }
                                },
                                onRemove = {
                                    if (selectedEditId == cell.item.id) {
                                        selectedEditId = null
                                    }
                                    itemBounds.remove(cell.item.id)
                                    onRemoveShortcut(cell.item.id)
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .zIndex(if (isDragging) 1f else 0f)
                            )
                        }
                        QuickAccessCell.AddButton -> {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable(onClick = onAddShortcutClick)
                                    .minimumInteractiveComponentSize()
                                    .padding(vertical = 2.dp)
                                    .testTag("quick_access_add_button")
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(46.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Add,
                                        contentDescription = stringResource(R.string.cd_add_shortcut),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                            }
                        }
                    }
                }
                repeat(5 - rowCells.size) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun QuickAccessTile(
    item: QuickAccessItem,
    isEditing: Boolean,
    isSelectedForEdit: Boolean,
    isDragging: Boolean,
    dragOffset: Offset,
    onBoundsChanged: (Rect) -> Unit,
    onDragStart: () -> Unit,
    onDragDelta: (Offset) -> Unit,
    onDragEnd: () -> Unit,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = if (isSelectedForEdit) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
        } else {
            MaterialTheme.colorScheme.background.copy(alpha = 0f)
        },
        shape = RoundedCornerShape(12.dp),
        border = if (isSelectedForEdit) {
            BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
        } else {
            null
        },
        modifier = modifier
            .onGloballyPositioned { coords ->
                if (!isDragging) {
                    onBoundsChanged(coords.boundsInRoot())
                }
            }
            .graphicsLayer {
                if (isDragging) {
                    translationX = dragOffset.x
                    translationY = dragOffset.y
                    scaleX = 1.08f
                    scaleY = 1.08f
                }
            }
            .pointerInput(isEditing, item.id) {
                if (!isEditing) return@pointerInput
                detectDragGestures(
                    onDragStart = { onDragStart() },
                    onDragEnd = { onDragEnd() },
                    onDragCancel = { onDragEnd() },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        onDragDelta(dragAmount)
                    }
                )
            }
            .clip(RoundedCornerShape(12.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .minimumInteractiveComponentSize()
            .padding(vertical = 4.dp)
            .testTag("shortcut_${item.id}")
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxWidth()
        ) {
            Box(contentAlignment = Alignment.TopEnd) {
                QuickAccessTileIcon(iconKey = item.iconKey, title = item.title)
                if (isEditing) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .offset(x = 5.dp, y = (-5).dp)
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.error)
                            .clickable(onClick = onRemove)
                            .testTag("remove_shortcut_${item.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = stringResource(R.string.cd_remove_shortcut),
                            tint = MaterialTheme.colorScheme.onError,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = item.title,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun AddQuickAccessDialog(
    onDismiss: () -> Unit,
    onAdd: (title: String, url: String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.quick_access_add_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.quick_access_name_hint)) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("add_shortcut_name_input")
                )
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    OutlinedTextField(
                        value = url,
                        onValueChange = { url = it },
                        label = { Text(stringResource(R.string.quick_access_url_hint)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("add_shortcut_url_input")
                    )
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel_button))
            }
        },
        confirmButton = {
            Button(
                onClick = { onAdd(name, url) },
                enabled = url.isNotBlank(),
                modifier = Modifier.testTag("add_shortcut_confirm_button")
            ) {
                Text(stringResource(R.string.quick_access_add_button))
            }
        }
    )
}

@Composable
private fun FindInPageBar(
    query: String,
    onQueryChanged: (String) -> Unit,
    onFindPrevious: () -> Unit,
    onFindNext: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shadowElevation = 5.dp,
        tonalElevation = 4.dp,
        shape = RoundedCornerShape(16.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)
        ) {
            Box(modifier = Modifier.weight(1f)) {
                if (query.isEmpty()) {
                    Text(
                        text = stringResource(R.string.find_hint),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 14.sp
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChanged,
                    singleLine = true,
                    textStyle = TextStyle(
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 14.sp
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onFindNext() }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("find_in_page_input")
                )
            }
            IconButton(
                onClick = onFindPrevious,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("find_prev_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.KeyboardArrowUp,
                    contentDescription = stringResource(R.string.cd_find_prev)
                )
            }
            IconButton(
                onClick = onFindNext,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("find_next_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.KeyboardArrowDown,
                    contentDescription = stringResource(R.string.cd_find_next)
                )
            }
            IconButton(
                onClick = onClose,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("find_close_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = stringResource(R.string.cd_close)
                )
            }
        }
    }
}
