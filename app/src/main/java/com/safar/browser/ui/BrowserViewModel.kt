package com.safar.browser.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.safar.browser.R
import com.safar.browser.data.AppThemeMode
import com.safar.browser.data.BrowserPreferencesRepository
import com.safar.browser.data.BrowserTabState
import com.safar.browser.data.CredentialVault
import com.safar.browser.data.PersonalProfile
import com.safar.browser.data.QuickAccessItem
import com.safar.browser.data.SafarBackupPayload
import com.safar.browser.data.SavedCredential
import com.safar.browser.data.SavedLinkItem
import com.safar.browser.data.SearchEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.UUID

data class PendingCredentialSave(
    val host: String,
    val scheme: String,
    val loginUrl: String,
    val siteTitle: String,
    val username: String,
    val password: String,
    val isUpdate: Boolean
)

data class BrowserUiState(
    val tabs: List<BrowserTabState> = emptyList(),
    val activeIndex: Int = 0,
    val addressInput: String = "",
    val findQuery: String = "",
    val showFindBar: Boolean = false,
    val desktopMode: Boolean = false,
    val searchEngine: SearchEngine = SearchEngine.GOOGLE,
    val addressAtBottom: Boolean = false,
    val themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    val bookmarks: List<SavedLinkItem> = emptyList(),
    val history: List<SavedLinkItem> = emptyList(),
    val savedPages: List<SavedLinkItem> = emptyList(),
    val quickAccessItems: List<QuickAccessItem> = QuickAccessItem.defaults(),
    val isEditingQuickAccess: Boolean = false,
    val adBlockEnabled: Boolean = false,
    val textZoomPercent: Int = 100,
    val savedCredentials: List<SavedCredential> = emptyList(),
    val personalProfile: PersonalProfile = PersonalProfile(),
    val savePasswordsEnabled: Boolean = true,
    val pendingSavePrompt: PendingCredentialSave? = null,
    val isInitializing: Boolean = true
) {
    val currentTab: BrowserTabState?
        get() = if (tabs.isEmpty()) null else tabs[activeIndex.coerceIn(0, tabs.lastIndex)]
}

sealed interface WebViewAction {
    data class LoadUrl(val tabId: String, val url: String) : WebViewAction
    data class GoBack(val tabId: String) : WebViewAction
    data class GoForward(val tabId: String) : WebViewAction
    data class Reload(val tabId: String) : WebViewAction
    data class StopLoading(val tabId: String) : WebViewAction
    data class FindInPage(val tabId: String, val query: String, val forward: Boolean) : WebViewAction
    data class ClearFind(val tabId: String) : WebViewAction
    data class SetDesktopMode(val tabId: String, val enabled: Boolean, val reload: Boolean) : WebViewAction
    data class SetTextZoom(val percent: Int) : WebViewAction
    data class ZoomStep(val tabId: String, val zoomIn: Boolean) : WebViewAction
    data class PrintPage(val tabId: String, val title: String) : WebViewAction
    data class SaveWebArchive(val tabId: String, val url: String, val title: String) : WebViewAction
    data class LoadSavedArchive(
        val tabId: String,
        val archivePath: String,
        val displayUrl: String,
        val title: String,
        val forceReload: Boolean = false
    ) : WebViewAction
    data class PauseHome(val tabId: String) : WebViewAction
    data class DestroyTab(val tabId: String) : WebViewAction
    data class DestroyTabs(val tabIds: List<String>) : WebViewAction
}

class BrowserViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = BrowserPreferencesRepository(application)
    private val credentialVault = CredentialVault(application)
    private val defaultTabTitle = application.getString(R.string.new_tab_title)

    private var pendingCredentialToFill: SavedCredential? = null

    @Volatile
    private var isAddressBarFocused: Boolean = false

    private val _uiState = MutableStateFlow(BrowserUiState())
    val uiState: StateFlow<BrowserUiState> = _uiState.asStateFlow()

    private val _snackbarMessages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val snackbarMessages: SharedFlow<String> = _snackbarMessages.asSharedFlow()

    private val _webViewActions = MutableSharedFlow<WebViewAction>(extraBufferCapacity = 16)
    val webViewActions: SharedFlow<WebViewAction> = _webViewActions.asSharedFlow()

    init {
        val initialTab = newTabState(isPrivate = false)
        _uiState.value = BrowserUiState(
            tabs = listOf(initialTab),
            activeIndex = 0,
            isInitializing = true
        )
        viewModelScope.launch(Dispatchers.IO) {
            val loaded = repository.loadAllPreferences()
            _uiState.update { state ->
                state.copy(
                    searchEngine = loaded.searchEngine,
                    addressAtBottom = loaded.addressAtBottom,
                    themeMode = loaded.themeMode,
                    bookmarks = loaded.bookmarks,
                    history = loaded.history,
                    savedPages = loaded.savedPages,
                    quickAccessItems = loaded.quickAccess,
                    adBlockEnabled = loaded.adBlockEnabled,
                    textZoomPercent = loaded.textZoomPercent,
                    savePasswordsEnabled = loaded.savePasswordsEnabled,
                    isInitializing = false
                )
            }
            val creds = credentialVault.loadCredentials()
            val profile = credentialVault.loadPersonalProfile()
            _uiState.update { state ->
                state.copy(
                    savedCredentials = creds,
                    personalProfile = profile
                )
            }
        }
    }

    private fun newTabState(isPrivate: Boolean): BrowserTabState =
        BrowserTabState(
            id = UUID.randomUUID().toString(),
            isPrivate = isPrivate,
            title = defaultTabTitle
        )

    fun setAddressBarFocused(focused: Boolean) {
        isAddressBarFocused = focused
    }

    fun onAddressInputChanged(value: String) {
        _uiState.update { it.copy(addressInput = value) }
    }

    fun onFindQueryChanged(value: String) {
        _uiState.update { it.copy(findQuery = value) }
    }

    fun showFindBar() {
        _uiState.update { it.copy(showFindBar = true) }
    }

    fun hideFindBar() {
        val currentId = _uiState.value.currentTab?.id
        _uiState.update { it.copy(showFindBar = false) }
        if (currentId != null) {
            _webViewActions.tryEmit(WebViewAction.ClearFind(currentId))
        }
    }

    fun runFind(forward: Boolean = true) {
        val state = _uiState.value
        val tab = state.currentTab ?: return
        val query = state.findQuery.trim()
        if (query.isEmpty() || tab.url.isEmpty()) return
        _webViewActions.tryEmit(WebViewAction.FindInPage(tab.id, query, forward))
    }

    fun createTab(isPrivate: Boolean = false, url: String? = null) {
        val tab = newTabState(isPrivate = isPrivate)
        _uiState.update { state ->
            val updatedTabs = state.tabs + tab
            state.copy(
                tabs = updatedTabs,
                activeIndex = updatedTabs.lastIndex,
                showFindBar = false,
                addressInput = ""
            )
        }
        if (!url.isNullOrBlank()) {
            navigate(url)
        }
    }

    fun createTabForNewWindow(): String {
        val isPrivate = _uiState.value.currentTab?.isPrivate == true
        val tab = newTabState(isPrivate = isPrivate)
        _uiState.update { state ->
            val updatedTabs = state.tabs + tab
            state.copy(
                tabs = updatedTabs,
                activeIndex = updatedTabs.lastIndex,
                showFindBar = false,
                addressInput = ""
            )
        }
        return tab.id
    }

    fun selectTab(index: Int) {
        _uiState.update { state ->
            if (index !in state.tabs.indices) return@update state
            val selected = state.tabs[index]
            state.copy(
                activeIndex = index,
                showFindBar = false,
                addressInput = selected.url,
                pendingSavePrompt = null
            )
        }
    }

    fun closeTab(index: Int) {
        val state = _uiState.value
        if (index !in state.tabs.indices) return
        val closedTab = state.tabs[index]
        _webViewActions.tryEmit(WebViewAction.DestroyTab(closedTab.id))

        if (state.tabs.size == 1) {
            val replacement = newTabState(isPrivate = closedTab.isPrivate)
            _uiState.update {
                it.copy(
                    tabs = listOf(replacement),
                    activeIndex = 0,
                    showFindBar = false,
                    addressInput = "",
                    pendingSavePrompt = null
                )
            }
            return
        }

        _uiState.update { current ->
            val updatedTabs = current.tabs.toMutableList().apply { removeAt(index) }
            var nextIndex = current.activeIndex
            if (nextIndex > index) nextIndex--
            if (nextIndex >= updatedTabs.size) nextIndex = updatedTabs.lastIndex
            val activeTab = updatedTabs[nextIndex]
            current.copy(
                tabs = updatedTabs,
                activeIndex = nextIndex,
                showFindBar = false,
                addressInput = activeTab.url,
                pendingSavePrompt = null
            )
        }
    }

    fun closeAllTabs() {
        val oldIds = _uiState.value.tabs.map { it.id }
        _webViewActions.tryEmit(WebViewAction.DestroyTabs(oldIds))
        val freshTab = newTabState(isPrivate = false)
        _uiState.update {
            it.copy(
                tabs = listOf(freshTab),
                activeIndex = 0,
                showFindBar = false,
                addressInput = "",
                pendingSavePrompt = null
            )
        }
    }

    fun resolveAddress(input: String): String {
        val value = input.trim()
        if (value.isEmpty()) return ""
        val parsed = runCatching { Uri.parse(value) }.getOrNull()
        val scheme = parsed?.scheme?.lowercase()
        if (parsed != null && (scheme == "http" || scheme == "https") && !parsed.host.isNullOrBlank()) {
            return value
        }
        if (!BrowserSecurityHelper.isDangerousScheme(value) &&
            !value.contains("://") &&
            !value.contains(' ') &&
            value.contains('.') &&
            !value.startsWith('.') &&
            !value.endsWith('.')
        ) {
            return "https://$value"
        }
        val encoded = URLEncoder.encode(value, StandardCharsets.UTF_8.name())
        return when (_uiState.value.searchEngine) {
            SearchEngine.DUCKDUCKGO -> "https://duckduckgo.com/?q=$encoded"
            SearchEngine.BING -> "https://www.bing.com/search?q=$encoded"
            SearchEngine.YAHOO -> "https://search.yahoo.com/search?p=$encoded"
            SearchEngine.GOOGLE -> "https://www.google.com/search?q=$encoded"
        }
    }

    fun navigate(rawInput: String? = null) {
        val state = _uiState.value
        val tab = state.currentTab ?: return
        val resolved = resolveAddress(rawInput ?: state.addressInput)
        if (resolved.isEmpty()) return

        _uiState.update { current ->
            val updatedTabs = current.tabs.map { item ->
                if (item.id == tab.id) {
                    item.copy(url = resolved, loading = true, offlineArchivePath = null)
                } else {
                    item
                }
            }
            current.copy(tabs = updatedTabs, addressInput = resolved)
        }
        _webViewActions.tryEmit(WebViewAction.LoadUrl(tab.id, resolved))
    }

    fun goHome() {
        val tab = _uiState.value.currentTab ?: return
        pendingCredentialToFill = null
        _uiState.update { current ->
            val updatedTabs = current.tabs.map { item ->
                if (item.id == tab.id) {
                    item.copy(
                        url = "",
                        title = defaultTabTitle,
                        loading = false,
                        progress = 0,
                        offlineArchivePath = null
                    )
                } else {
                    item
                }
            }
            current.copy(
                tabs = updatedTabs,
                showFindBar = false,
                addressInput = "",
                pendingSavePrompt = null
            )
        }
        _webViewActions.tryEmit(WebViewAction.ClearFind(tab.id))
        _webViewActions.tryEmit(WebViewAction.PauseHome(tab.id))
    }

    fun goBack() {
        val tab = _uiState.value.currentTab ?: return
        if (tab.url.isEmpty()) return
        if (tab.canGoBack) {
            _webViewActions.tryEmit(WebViewAction.GoBack(tab.id))
        } else {
            goHome()
        }
    }

    fun onWebCannotGoBack(tabId: String) {
        if (_uiState.value.currentTab?.id == tabId) {
            goHome()
        }
    }

    fun goForward() {
        val tab = _uiState.value.currentTab ?: return
        if (tab.url.isEmpty()) {
            if (tab.canGoForward) {
                _webViewActions.tryEmit(WebViewAction.GoForward(tab.id))
            }
            return
        }
        if (tab.canGoForward) {
            _webViewActions.tryEmit(WebViewAction.GoForward(tab.id))
        }
    }

    fun reloadOrStop() {
        val tab = _uiState.value.currentTab ?: return
        if (tab.loading) {
            _webViewActions.tryEmit(WebViewAction.StopLoading(tab.id))
        } else if (tab.url.isNotEmpty()) {
            _webViewActions.tryEmit(WebViewAction.Reload(tab.id))
        }
    }

    fun toggleDesktopMode(enabled: Boolean) {
        val tab = _uiState.value.currentTab ?: return
        _uiState.update { it.copy(desktopMode = enabled) }
        _webViewActions.tryEmit(
            WebViewAction.SetDesktopMode(
                tabId = tab.id,
                enabled = enabled,
                reload = tab.url.isNotEmpty()
            )
        )
    }

    fun onWebProgressChanged(tabId: String, progress: Int) {
        _uiState.update { state ->
            val currentTab = state.tabs.firstOrNull { it.id == tabId } ?: return@update state
            val isLoading = progress < 100
            if (progress in 1..99 &&
                currentTab.loading == isLoading &&
                kotlin.math.abs(progress - currentTab.progress) < 5
            ) {
                return@update state
            }
            val updatedTabs = state.tabs.map { tab ->
                if (tab.id == tabId) {
                    tab.copy(progress = progress, loading = isLoading)
                } else {
                    tab
                }
            }
            state.copy(tabs = updatedTabs)
        }
    }

    fun onWebPageStarted(
        tabId: String,
        url: String,
        canGoBack: Boolean,
        canGoForward: Boolean,
        isOffline: Boolean = false
    ) {
        _uiState.update { state ->
            val updatedTabs = state.tabs.map { tab ->
                if (tab.id == tabId) {
                    tab.copy(
                        url = url,
                        loading = true,
                        canGoBack = canGoBack,
                        canGoForward = canGoForward,
                        offlineArchivePath = if (isOffline) tab.offlineArchivePath else null
                    )
                } else {
                    tab
                }
            }
            val isCurrent = state.currentTab?.id == tabId
            state.copy(
                tabs = updatedTabs,
                addressInput = if (isCurrent && !isAddressBarFocused) url else state.addressInput
            )
        }
    }

    fun onWebPageFinished(
        tabId: String,
        url: String,
        title: String?,
        canGoBack: Boolean,
        canGoForward: Boolean
    ) {
        val resolvedTitle = title?.takeIf { it.isNotBlank() } ?: url
        var shouldPersist = false
        var isPrivateTab = false

        _uiState.update { state ->
            val targetTab = state.tabs.firstOrNull { it.id == tabId }
            isPrivateTab = targetTab?.isPrivate == true
            val updatedTabs = state.tabs.map { tab ->
                if (tab.id == tabId) {
                    tab.copy(
                        url = url,
                        title = resolvedTitle,
                        loading = false,
                        progress = 100,
                        canGoBack = canGoBack,
                        canGoForward = canGoForward
                    )
                } else {
                    tab
                }
            }
            val updatedHistory = if (!isPrivateTab &&
                BrowserSecurityHelper.isHttpOrHttps(url) &&
                !url.startsWith("https://safar.offline/", ignoreCase = true)
            ) {
                shouldPersist = true
                (listOf(SavedLinkItem(resolvedTitle, url)) +
                    state.history.filterNot { it.url == url }).take(MAX_HISTORY_SIZE)
            } else {
                state.history
            }
            val isCurrent = state.currentTab?.id == tabId
            state.copy(
                tabs = updatedTabs,
                history = updatedHistory,
                addressInput = if (isCurrent && !isAddressBarFocused) url else state.addressInput
            )
        }

        if (shouldPersist) {
            persistHistory()
        }
    }

    fun onWebTitleReceived(tabId: String, title: String?) {
        if (title.isNullOrBlank()) return
        _uiState.update { state ->
            val updatedTabs = state.tabs.map { tab ->
                if (tab.id == tabId && tab.url.isNotEmpty()) tab.copy(title = title) else tab
            }
            state.copy(tabs = updatedTabs)
        }
    }

    fun onWebNavigationHistoryUpdated(tabId: String, canGoBack: Boolean, canGoForward: Boolean) {
        _uiState.update { state ->
            val updatedTabs = state.tabs.map { tab ->
                if (tab.id == tabId) tab.copy(canGoBack = canGoBack, canGoForward = canGoForward) else tab
            }
            state.copy(tabs = updatedTabs)
        }
    }

    fun onWebMainFrameError(tabId: String) {
        _uiState.update { state ->
            val updatedTabs = state.tabs.map { tab ->
                if (tab.id == tabId) tab.copy(loading = false) else tab
            }
            state.copy(tabs = updatedTabs)
        }
        emitMessage(R.string.msg_load_error)
    }

    fun onOpenLinkError() {
        emitMessage(R.string.msg_open_link_error)
    }

    fun addBookmark() {
        val tab = _uiState.value.currentTab
        if (tab == null || tab.url.isEmpty()) {
            emitMessage(R.string.msg_bookmark_open_first)
            return
        }
        if (_uiState.value.bookmarks.any { it.url == tab.url }) {
            emitMessage(R.string.msg_bookmark_exists)
            return
        }
        _uiState.update { state ->
            state.copy(bookmarks = listOf(SavedLinkItem(tab.title, tab.url)) + state.bookmarks)
        }
        persistBookmarks()
        emitMessage(R.string.msg_bookmark_added)
    }

    fun savePage() {
        val tab = _uiState.value.currentTab
        if (tab == null || tab.url.isEmpty() || !BrowserSecurityHelper.isHttpOrHttps(tab.url)) {
            emitMessage(R.string.msg_save_no_page)
            return
        }
        val existing = _uiState.value.savedPages.firstOrNull { it.url == tab.url }
        val existingHtmlPath = existing?.archivePath?.takeIf { it.endsWith(".html", ignoreCase = true) }
        if (existingHtmlPath != null) {
            viewModelScope.launch {
                val valid = withContext(Dispatchers.IO) {
                    OfflinePageManager.isAllowedSavedFile(getApplication(), existingHtmlPath) != null
                }
                if (valid) {
                    emitMessage(R.string.msg_save_exists)
                } else {
                    emitMessage(R.string.msg_save_in_progress)
                    _webViewActions.tryEmit(
                        WebViewAction.SaveWebArchive(
                            tabId = tab.id,
                            url = tab.url,
                            title = tab.title
                        )
                    )
                }
            }
            return
        }
        emitMessage(R.string.msg_save_in_progress)
        _webViewActions.tryEmit(
            WebViewAction.SaveWebArchive(
                tabId = tab.id,
                url = tab.url,
                title = tab.title
            )
        )
    }

    fun onWebArchiveSaved(url: String, title: String, archivePath: String) {
        val resolvedTitle = title.ifBlank { url }
        val now = System.currentTimeMillis()
        val previousPaths = _uiState.value.savedPages
            .filter { it.url == url && !it.archivePath.isNullOrBlank() && it.archivePath != archivePath }
            .mapNotNull { it.archivePath }

        val newItem = SavedLinkItem(
            title = resolvedTitle,
            url = url,
            archivePath = archivePath,
            savedAtMillis = now
        )
        _uiState.update { state ->
            val filtered = state.savedPages.filterNot { it.url == url }
            state.copy(savedPages = listOf(newItem) + filtered)
        }
        persistSavedPages()
        if (previousPaths.isNotEmpty()) {
            viewModelScope.launch(Dispatchers.IO) {
                previousPaths.forEach { oldPath ->
                    OfflinePageManager.isAllowedSavedFile(getApplication(), oldPath)?.delete()
                }
            }
        }
        emitMessage(R.string.msg_save_added)
    }

    fun openSavedItem(item: SavedLinkItem, inNewTab: Boolean = false, isPrivate: Boolean = false) {
        val archivePath = item.archivePath
        if (archivePath.isNullOrBlank()) {
            if (inNewTab) {
                createTab(isPrivate = isPrivate, url = item.url)
            } else {
                navigate(item.url)
            }
            return
        }

        if (inNewTab) {
            createTab(isPrivate = isPrivate)
        }
        val tab = _uiState.value.currentTab ?: return
        viewModelScope.launch {
            val archiveFile = withContext(Dispatchers.IO) {
                OfflinePageManager.isAllowedSavedFile(getApplication(), archivePath)
            }
            if (archiveFile == null) {
                if (_uiState.value.currentTab?.id == tab.id) {
                    navigate(item.url)
                }
                return@launch
            }
            _uiState.update { current ->
                val updatedTabs = current.tabs.map { t ->
                    if (t.id == tab.id) {
                        t.copy(
                            url = item.url,
                            title = item.title,
                            loading = true,
                            offlineArchivePath = archiveFile.absolutePath
                        )
                    } else {
                        t
                    }
                }
                current.copy(
                    tabs = updatedTabs,
                    addressInput = if (current.currentTab?.id == tab.id) item.url else current.addressInput
                )
            }
            _webViewActions.tryEmit(
                WebViewAction.LoadSavedArchive(
                    tabId = tab.id,
                    archivePath = archiveFile.absolutePath,
                    displayUrl = item.url,
                    title = item.title
                )
            )
        }
    }

    fun deleteBookmarkAt(index: Int) {
        _uiState.update { state ->
            if (index !in state.bookmarks.indices) return@update state
            state.copy(bookmarks = state.bookmarks.toMutableList().apply { removeAt(index) })
        }
        persistBookmarks()
    }

    fun deleteHistoryAt(index: Int) {
        _uiState.update { state ->
            if (index !in state.history.indices) return@update state
            state.copy(history = state.history.toMutableList().apply { removeAt(index) })
        }
        persistHistory()
    }

    fun deleteSavedPageAt(index: Int) {
        val removed = _uiState.value.savedPages.getOrNull(index)
        _uiState.update { state ->
            if (index !in state.savedPages.indices) return@update state
            state.copy(savedPages = state.savedPages.toMutableList().apply { removeAt(index) })
        }
        persistSavedPages()
        val archivePath = removed?.archivePath
        if (!archivePath.isNullOrBlank()) {
            viewModelScope.launch(Dispatchers.IO) {
                OfflinePageManager.isAllowedSavedFile(getApplication(), archivePath)?.delete()
            }
        }
    }

    fun clearHistory(showSnackbar: Boolean = false) {
        _uiState.update { it.copy(history = emptyList()) }
        persistHistory()
        if (showSnackbar) {
            emitMessage(R.string.msg_history_cleared)
        }
    }

    fun setSearchEngine(engine: SearchEngine) {
        _uiState.update { it.copy(searchEngine = engine) }
        viewModelScope.launch(Dispatchers.IO) { repository.saveSearchEngine(engine) }
    }

    fun setAddressAtBottom(atBottom: Boolean) {
        _uiState.update { it.copy(addressAtBottom = atBottom) }
        viewModelScope.launch(Dispatchers.IO) { repository.saveAddressAtBottom(atBottom) }
    }

    fun setThemeMode(mode: AppThemeMode) {
        _uiState.update { it.copy(themeMode = mode) }
        viewModelScope.launch(Dispatchers.IO) { repository.saveThemeMode(mode) }
    }

    fun toggleEditQuickAccess() {
        _uiState.update { it.copy(isEditingQuickAccess = !it.isEditingQuickAccess) }
    }

    fun addQuickAccessItem(title: String, rawUrl: String) {
        val cleanUrl = resolveAddress(rawUrl)
        if (cleanUrl.isEmpty()) return
        val cleanTitle = title.trim().ifEmpty {
            runCatching { Uri.parse(cleanUrl).host?.removePrefix("www.") }.getOrNull() ?: cleanUrl
        }
        val newItem = QuickAccessItem(
            id = UUID.randomUUID().toString(),
            title = cleanTitle,
            url = cleanUrl,
            iconKey = "custom"
        )
        _uiState.update { state ->
            state.copy(quickAccessItems = state.quickAccessItems + newItem)
        }
        persistQuickAccess()
    }

    fun removeQuickAccessItem(id: String) {
        _uiState.update { state ->
            state.copy(quickAccessItems = state.quickAccessItems.filterNot { it.id == id })
        }
        persistQuickAccess()
    }

    fun moveQuickAccessItem(fromIndex: Int, toIndex: Int) {
        _uiState.update { state ->
            val list = state.quickAccessItems.toMutableList()
            if (fromIndex !in list.indices || toIndex !in list.indices || fromIndex == toIndex) {
                return@update state
            }
            val moved = list.removeAt(fromIndex)
            list.add(toIndex, moved)
            state.copy(quickAccessItems = list)
        }
    }

    fun persistQuickAccessOrder() {
        persistQuickAccess()
    }

    fun addCurrentPageToQuickAccess() {
        val tab = _uiState.value.currentTab
        if (tab == null || tab.url.isEmpty()) return
        if (_uiState.value.quickAccessItems.any { it.url == tab.url }) {
            emitMessage(R.string.msg_quick_access_added)
            return
        }
        val newItem = QuickAccessItem(
            id = UUID.randomUUID().toString(),
            title = tab.title.ifBlank { tab.url },
            url = tab.url,
            iconKey = "custom"
        )
        _uiState.update { state ->
            state.copy(quickAccessItems = state.quickAccessItems + newItem)
        }
        persistQuickAccess()
        emitMessage(R.string.msg_quick_access_added)
    }

    fun setAdBlockEnabled(enabled: Boolean) {
        _uiState.update { it.copy(adBlockEnabled = enabled) }
        viewModelScope.launch(Dispatchers.IO) { repository.saveAdBlockEnabled(enabled) }
    }

    fun setTextZoomPercent(percent: Int) {
        val clamped = percent.coerceIn(50, 200)
        if (_uiState.value.textZoomPercent == clamped) return
        _uiState.update { it.copy(textZoomPercent = clamped) }
        _webViewActions.tryEmit(WebViewAction.SetTextZoom(clamped))
        viewModelScope.launch(Dispatchers.IO) { repository.saveTextZoomPercent(clamped) }
    }

    fun zoomCurrentPage(zoomIn: Boolean) {
        val tab = _uiState.value.currentTab ?: return
        if (tab.url.isEmpty()) return
        _webViewActions.tryEmit(WebViewAction.ZoomStep(tab.id, zoomIn))
    }

    fun printCurrentPage() {
        val tab = _uiState.value.currentTab ?: return
        if (tab.url.isEmpty()) return
        _webViewActions.tryEmit(WebViewAction.PrintPage(tab.id, tab.title))
    }

    fun exportBackupToUri(uri: Uri, onComplete: (Boolean) -> Unit) {
        val state = _uiState.value
        val payload = SafarBackupPayload(
            version = 1,
            exportedAtMillis = System.currentTimeMillis(),
            bookmarks = state.bookmarks,
            history = state.history,
            savedPages = state.savedPages,
            quickAccess = state.quickAccessItems,
            searchEngine = state.searchEngine.label,
            addressAtBottom = state.addressAtBottom,
            themeMode = state.themeMode.key,
            adBlockEnabled = state.adBlockEnabled,
            textZoomPercent = state.textZoomPercent
        )
        viewModelScope.launch {
            val success = withContext(Dispatchers.IO) {
                runCatching {
                    val encoded = repository.encodeBackup(payload)
                    getApplication<Application>().contentResolver.openOutputStream(uri)?.use { stream ->
                        stream.write(encoded.toByteArray(StandardCharsets.UTF_8))
                        stream.flush()
                    } ?: error("Cannot open output stream")
                }.isSuccess
            }
            onComplete(success)
        }
    }

    fun parseBackupFromUri(uri: Uri, onParsed: (SafarBackupPayload?) -> Unit) {
        viewModelScope.launch {
            val parsed = withContext(Dispatchers.IO) {
                runCatching {
                    val raw = getApplication<Application>().contentResolver
                        .openInputStream(uri)
                        ?.bufferedReader(StandardCharsets.UTF_8)
                        ?.use { it.readText() }
                        ?: return@runCatching null
                    repository.decodeBackup(raw)
                }.getOrNull()
            }
            onParsed(parsed)
        }
    }

    fun applyBackup(payload: SafarBackupPayload) {
        val clampedZoom = payload.textZoomPercent.coerceIn(50, 200)
        val app = getApplication<Application>()
        val safeBookmarks = payload.bookmarks.filter { BrowserSecurityHelper.isHttpOrHttps(it.url) }
        val safeHistory = payload.history.filter { BrowserSecurityHelper.isHttpOrHttps(it.url) }.take(MAX_HISTORY_SIZE)
        val safeSavedPages = payload.savedPages
            .filter { BrowserSecurityHelper.isHttpOrHttps(it.url) }
            .map { item ->
                val validArchive = OfflinePageManager.isAllowedSavedFile(app, item.archivePath)?.canonicalPath
                item.copy(archivePath = validArchive)
            }
        val safeQuickAccess = payload.quickAccess
            .filter { BrowserSecurityHelper.isHttpOrHttps(it.url) }
            .ifEmpty { QuickAccessItem.defaults() }

        _uiState.update { state ->
            state.copy(
                bookmarks = safeBookmarks,
                history = safeHistory,
                savedPages = safeSavedPages,
                quickAccessItems = safeQuickAccess,
                searchEngine = SearchEngine.fromLabel(payload.searchEngine),
                addressAtBottom = payload.addressAtBottom,
                themeMode = AppThemeMode.fromKey(payload.themeMode),
                adBlockEnabled = payload.adBlockEnabled,
                textZoomPercent = clampedZoom
            )
        }
        _webViewActions.tryEmit(WebViewAction.SetTextZoom(clampedZoom))
        persistState()
    }

    fun notifyMessage(resId: Int) {
        emitMessage(resId)
    }

    fun notifyLinkCopied() {
        emitMessage(R.string.msg_link_copied)
    }

    fun onWebCredentialsSubmitted(
        tabId: String,
        url: String,
        title: String?,
        username: String,
        password: String
    ) {
        val state = _uiState.value
        val tab = state.tabs.firstOrNull { it.id == tabId } ?: return
        if (tab.isPrivate || !state.savePasswordsEnabled || password.isBlank()) return

        val origin = parseOrigin(url) ?: return
        val (scheme, host) = origin
        val cleanUser = username.trim()

        val sameHostCreds = state.savedCredentials.filter {
            normalizeHostKey(it.host) == host
        }
        val exactMatch = sameHostCreds.firstOrNull {
            it.username.equals(cleanUser, ignoreCase = true) && it.password == password
        }
        if (exactMatch != null) {
            return
        }

        val samePassMatch = sameHostCreds.firstOrNull {
            it.password == password && (cleanUser.isEmpty() || it.username.isBlank())
        }
        if (samePassMatch != null) {
            if (samePassMatch.username.isBlank() && cleanUser.isNotEmpty()) {
                val now = System.currentTimeMillis()
                var updatedList: List<SavedCredential> = emptyList()
                _uiState.update { current ->
                    updatedList = current.savedCredentials.map { item ->
                        if (item.id == samePassMatch.id) {
                            item.copy(username = cleanUser, updatedAtMillis = now)
                        } else {
                            item
                        }
                    }
                    current.copy(savedCredentials = updatedList)
                }
                persistCredentialsAsync(updatedList)
            }
            return
        }

        val existingForUser = if (cleanUser.isNotEmpty()) {
            sameHostCreds.firstOrNull { it.username.equals(cleanUser, ignoreCase = true) }
        } else {
            null
        }

        _uiState.update { current ->
            current.copy(
                pendingSavePrompt = PendingCredentialSave(
                    host = host,
                    scheme = scheme,
                    loginUrl = url,
                    siteTitle = title?.takeIf { it.isNotBlank() } ?: host,
                    username = cleanUser,
                    password = password,
                    isUpdate = existingForUser != null
                )
            )
        }
    }

    fun confirmSavePendingCredential() {
        val prompt = _uiState.value.pendingSavePrompt ?: return
        val normalizedPromptHost = normalizeHostKey(prompt.host)
        val now = System.currentTimeMillis()
        var updatedList: List<SavedCredential> = emptyList()
        _uiState.update { state ->
            val existingIndex = state.savedCredentials.indexOfFirst {
                normalizeHostKey(it.host) == normalizedPromptHost &&
                    it.username.equals(prompt.username, ignoreCase = true)
            }
            val list = state.savedCredentials.toMutableList()
            if (existingIndex != -1) {
                val old = list[existingIndex]
                list[existingIndex] = old.copy(
                    host = normalizedPromptHost,
                    scheme = prompt.scheme,
                    loginUrl = prompt.loginUrl,
                    siteTitle = prompt.siteTitle,
                    username = prompt.username,
                    password = prompt.password,
                    updatedAtMillis = now
                )
            } else {
                list.add(
                    0,
                    SavedCredential(
                        id = UUID.randomUUID().toString(),
                        host = normalizedPromptHost,
                        scheme = prompt.scheme,
                        loginUrl = prompt.loginUrl,
                        siteTitle = prompt.siteTitle,
                        username = prompt.username,
                        password = prompt.password,
                        updatedAtMillis = now
                    )
                )
            }
            updatedList = list
            state.copy(
                savedCredentials = list,
                pendingSavePrompt = null
            )
        }
        persistCredentialsAsync(updatedList)
        emitMessage(if (prompt.isUpdate) R.string.msg_credential_updated else R.string.msg_credential_saved)
    }

    fun dismissSavePendingCredential() {
        _uiState.update { it.copy(pendingSavePrompt = null) }
    }

    fun getCredentialToPopulate(tabId: String, pageUrl: String): Pair<SavedCredential, Boolean>? {
        val state = _uiState.value
        val tab = state.tabs.firstOrNull { it.id == tabId } ?: return null
        if (tab.isPrivate) return null
        val matches = findMatchingCredentials(pageUrl, state.savedCredentials)
        if (matches.isEmpty()) return null
        val pending = pendingCredentialToFill
        if (pending != null) {
            val targeted = matches.firstOrNull { it.id == pending.id }
            if (targeted != null) {
                return targeted to true
            }
        }
        val primary = matches.maxByOrNull { it.updatedAtMillis } ?: return null
        return primary to false
    }

    fun onCredentialPopulated(credentialId: String) {
        if (pendingCredentialToFill?.id == credentialId) {
            pendingCredentialToFill = null
        }
    }

    fun openAndLoginWithCredential(credential: SavedCredential) {
        pendingCredentialToFill = credential
        navigate(credential.loginUrl)
    }

    fun addManualCredential(siteName: String, rawUrl: String, username: String, password: String) {
        val resolvedUrl = resolveAddress(rawUrl)
        val origin = parseOrigin(resolvedUrl) ?: return
        val (scheme, host) = origin
        val cleanUser = username.trim()
        if (cleanUser.isEmpty() || password.isEmpty()) return
        val cleanTitle = siteName.trim().ifEmpty { host }
        val now = System.currentTimeMillis()
        var updatedList: List<SavedCredential> = emptyList()
        _uiState.update { state ->
            val existingIdx = state.savedCredentials.indexOfFirst {
                normalizeHostKey(it.host) == host && it.username.equals(cleanUser, ignoreCase = true)
            }
            val list = state.savedCredentials.toMutableList()
            if (existingIdx != -1) {
                list[existingIdx] = list[existingIdx].copy(
                    host = host,
                    scheme = scheme,
                    loginUrl = resolvedUrl,
                    siteTitle = cleanTitle,
                    password = password,
                    updatedAtMillis = now
                )
            } else {
                list.add(
                    0,
                    SavedCredential(
                        id = UUID.randomUUID().toString(),
                        host = host,
                        scheme = scheme,
                        loginUrl = resolvedUrl,
                        siteTitle = cleanTitle,
                        username = cleanUser,
                        password = password,
                        updatedAtMillis = now
                    )
                )
            }
            updatedList = list
            state.copy(savedCredentials = list)
        }
        persistCredentialsAsync(updatedList)
        emitMessage(R.string.msg_credential_saved)
    }

    fun deleteCredential(id: String) {
        var updatedList: List<SavedCredential> = emptyList()
        _uiState.update { state ->
            updatedList = state.savedCredentials.filterNot { it.id == id }
            state.copy(savedCredentials = updatedList)
        }
        persistCredentialsAsync(updatedList)
        emitMessage(R.string.msg_credential_deleted)
    }

    fun clearAllCredentials() {
        _uiState.update {
            it.copy(savedCredentials = emptyList())
        }
        persistCredentialsAsync(emptyList())
        emitMessage(R.string.msg_credentials_cleared)
    }

    fun setSavePasswordsEnabled(enabled: Boolean) {
        _uiState.update { state ->
            state.copy(
                savePasswordsEnabled = enabled,
                pendingSavePrompt = if (enabled) state.pendingSavePrompt else null
            )
        }
        viewModelScope.launch(Dispatchers.IO) {
            repository.savePasswordPreferences(enabled)
        }
    }

    fun savePersonalProfile(profile: PersonalProfile) {
        val cleaned = PersonalProfile(
            fullName = profile.fullName.trim(),
            email = profile.email.trim(),
            phone = profile.phone.trim(),
            address = profile.address.trim()
        )
        _uiState.update { it.copy(personalProfile = cleaned) }
        viewModelScope.launch(Dispatchers.IO) {
            credentialVault.savePersonalProfile(cleaned)
        }
    }

    private fun normalizeHostKey(host: String): String =
        host.trim().lowercase().removePrefix("www.")

    private fun parseOrigin(url: String): Pair<String, String>? {
        val parsed = runCatching { Uri.parse(url) }.getOrNull() ?: return null
        val scheme = parsed.scheme?.lowercase() ?: return null
        if (scheme != "http" && scheme != "https") return null
        val host = parsed.host?.let(::normalizeHostKey)?.takeIf { it.isNotBlank() }
            ?: return null
        return scheme to host
    }

    private fun findMatchingCredentials(
        pageUrl: String,
        allCredentials: List<SavedCredential>
    ): List<SavedCredential> {
        val origin = parseOrigin(pageUrl) ?: return emptyList()
        val (pageScheme, pageHost) = origin
        return allCredentials.filter { cred ->
            val credHost = normalizeHostKey(cred.host)
            if (credHost != pageHost) return@filter false
            if (cred.scheme.equals("https", ignoreCase = true)) {
                pageScheme == "https"
            } else {
                true
            }
        }
    }

    private fun emitMessage(resId: Int) {
        _snackbarMessages.tryEmit(getApplication<Application>().getString(resId))
    }

    private fun persistCredentialsAsync(credentials: List<SavedCredential>) {
        viewModelScope.launch(Dispatchers.IO) {
            credentialVault.saveCredentials(credentials)
        }
    }

    private fun persistBookmarks() {
        val currentBookmarks = _uiState.value.bookmarks
        viewModelScope.launch(Dispatchers.IO) {
            repository.saveBookmarks(currentBookmarks)
        }
    }

    private fun persistHistory() {
        val currentHistory = _uiState.value.history
        viewModelScope.launch(Dispatchers.IO) {
            repository.saveHistory(currentHistory)
        }
    }

    private fun persistSavedPages() {
        val currentSaved = _uiState.value.savedPages
        viewModelScope.launch(Dispatchers.IO) {
            repository.saveSavedPages(currentSaved)
        }
    }

    private fun persistQuickAccess() {
        val currentQuickAccess = _uiState.value.quickAccessItems
        viewModelScope.launch(Dispatchers.IO) {
            repository.saveQuickAccess(currentQuickAccess)
        }
    }

    private fun persistState() {
        val state = _uiState.value
        viewModelScope.launch(Dispatchers.IO) {
            repository.saveAll(
                bookmarks = state.bookmarks,
                history = state.history,
                savedPages = state.savedPages,
                quickAccess = state.quickAccessItems,
                searchEngine = state.searchEngine,
                addressAtBottom = state.addressAtBottom,
                themeMode = state.themeMode,
                adBlockEnabled = state.adBlockEnabled,
                textZoomPercent = state.textZoomPercent
            )
        }
    }

    companion object {
        private const val MAX_HISTORY_SIZE = 500
    }
}
