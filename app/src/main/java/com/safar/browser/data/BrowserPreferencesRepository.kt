package com.safar.browser.data

import android.content.Context
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class BrowserPreferencesRepository(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun loadBookmarks(): List<SavedLinkItem> = readItems(KEY_BOOKMARKS)

    fun loadHistory(): List<SavedLinkItem> = readItems(KEY_HISTORY)

    fun loadSavedPages(): List<SavedLinkItem> = readItems(KEY_SAVED_PAGES)

    fun loadQuickAccess(): List<QuickAccessItem> {
        val raw = prefs.getString(KEY_QUICK_ACCESS, null)
            ?: return QuickAccessItem.defaults()
        return try {
            json.decodeFromString<List<QuickAccessItem>>(raw)
        } catch (_: Exception) {
            QuickAccessItem.defaults()
        }
    }

    fun loadSearchEngine(): SearchEngine =
        SearchEngine.fromLabel(prefs.getString(KEY_SEARCH_ENGINE, SearchEngine.GOOGLE.label))

    fun loadAddressAtBottom(): Boolean =
        prefs.getBoolean(KEY_ADDRESS_AT_BOTTOM, false)

    fun loadThemeMode(): AppThemeMode =
        AppThemeMode.fromKey(prefs.getString(KEY_THEME_MODE, AppThemeMode.SYSTEM.key))

    fun loadAdBlockEnabled(): Boolean =
        prefs.getBoolean(KEY_AD_BLOCK_ENABLED, false)

    fun loadTextZoomPercent(): Int =
        prefs.getInt(KEY_TEXT_ZOOM_PERCENT, 100).coerceIn(50, 200)

    fun loadSavePasswordsEnabled(): Boolean =
        prefs.getBoolean(KEY_SAVE_PASSWORDS_ENABLED, true)

    data class LoadedPreferences(
        val bookmarks: List<SavedLinkItem>,
        val history: List<SavedLinkItem>,
        val savedPages: List<SavedLinkItem>,
        val quickAccess: List<QuickAccessItem>,
        val searchEngine: SearchEngine,
        val addressAtBottom: Boolean,
        val themeMode: AppThemeMode,
        val adBlockEnabled: Boolean,
        val textZoomPercent: Int,
        val savePasswordsEnabled: Boolean
    )

    fun loadAllPreferences(): LoadedPreferences = LoadedPreferences(
        bookmarks = loadBookmarks(),
        history = loadHistory(),
        savedPages = loadSavedPages(),
        quickAccess = loadQuickAccess(),
        searchEngine = loadSearchEngine(),
        addressAtBottom = loadAddressAtBottom(),
        themeMode = loadThemeMode(),
        adBlockEnabled = loadAdBlockEnabled(),
        textZoomPercent = loadTextZoomPercent(),
        savePasswordsEnabled = loadSavePasswordsEnabled()
    )

    fun savePasswordPreferences(savePasswordsEnabled: Boolean) {
        prefs.edit()
            .putBoolean(KEY_SAVE_PASSWORDS_ENABLED, savePasswordsEnabled)
            .apply()
    }

    fun saveAll(
        bookmarks: List<SavedLinkItem>,
        history: List<SavedLinkItem>,
        savedPages: List<SavedLinkItem>,
        quickAccess: List<QuickAccessItem>,
        searchEngine: SearchEngine,
        addressAtBottom: Boolean,
        themeMode: AppThemeMode,
        adBlockEnabled: Boolean,
        textZoomPercent: Int
    ) {
        prefs.edit()
            .putString(KEY_BOOKMARKS, json.encodeToString(bookmarks))
            .putString(KEY_HISTORY, json.encodeToString(history))
            .putString(KEY_SAVED_PAGES, json.encodeToString(savedPages))
            .putString(KEY_QUICK_ACCESS, json.encodeToString(quickAccess))
            .putString(KEY_SEARCH_ENGINE, searchEngine.label)
            .putBoolean(KEY_ADDRESS_AT_BOTTOM, addressAtBottom)
            .putString(KEY_THEME_MODE, themeMode.key)
            .putBoolean(KEY_AD_BLOCK_ENABLED, adBlockEnabled)
            .putInt(KEY_TEXT_ZOOM_PERCENT, textZoomPercent)
            .apply()
    }

    fun saveBookmarks(bookmarks: List<SavedLinkItem>) {
        prefs.edit()
            .putString(KEY_BOOKMARKS, json.encodeToString(bookmarks))
            .apply()
    }

    fun saveHistory(history: List<SavedLinkItem>) {
        prefs.edit()
            .putString(KEY_HISTORY, json.encodeToString(history))
            .apply()
    }

    fun saveSavedPages(savedPages: List<SavedLinkItem>) {
        prefs.edit()
            .putString(KEY_SAVED_PAGES, json.encodeToString(savedPages))
            .apply()
    }

    fun saveQuickAccess(quickAccess: List<QuickAccessItem>) {
        prefs.edit()
            .putString(KEY_QUICK_ACCESS, json.encodeToString(quickAccess))
            .apply()
    }

    fun saveSearchEngine(engine: SearchEngine) {
        prefs.edit().putString(KEY_SEARCH_ENGINE, engine.label).apply()
    }

    fun saveAddressAtBottom(atBottom: Boolean) {
        prefs.edit().putBoolean(KEY_ADDRESS_AT_BOTTOM, atBottom).apply()
    }

    fun saveThemeMode(mode: AppThemeMode) {
        prefs.edit().putString(KEY_THEME_MODE, mode.key).apply()
    }

    fun saveAdBlockEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AD_BLOCK_ENABLED, enabled).apply()
    }

    fun saveTextZoomPercent(percent: Int) {
        prefs.edit().putInt(KEY_TEXT_ZOOM_PERCENT, percent.coerceIn(50, 200)).apply()
    }

    fun encodeBackup(payload: SafarBackupPayload): String =
        json.encodeToString(payload)

    fun decodeBackup(rawJson: String): SafarBackupPayload? =
        try {
            json.decodeFromString<SafarBackupPayload>(rawJson)
        } catch (_: Exception) {
            null
        }

    private fun readItems(key: String): List<SavedLinkItem> {
        val raw = prefs.getString(key, null) ?: return emptyList()
        return try {
            json.decodeFromString<List<SavedLinkItem>>(raw)
        } catch (_: Exception) {
            emptyList()
        }
    }

    companion object {
        private const val PREFS_NAME = "safar_browser_prefs"
        private const val KEY_BOOKMARKS = "bookmarks"
        private const val KEY_HISTORY = "history"
        private const val KEY_SAVED_PAGES = "savedPages"
        private const val KEY_QUICK_ACCESS = "quickAccess"
        private const val KEY_SEARCH_ENGINE = "searchEngine"
        private const val KEY_ADDRESS_AT_BOTTOM = "addressAtBottom"
        private const val KEY_THEME_MODE = "themeMode"
        private const val KEY_AD_BLOCK_ENABLED = "adBlockEnabled"
        private const val KEY_TEXT_ZOOM_PERCENT = "textZoomPercent"
        private const val KEY_SAVE_PASSWORDS_ENABLED = "savePasswordsEnabled"
    }
}
