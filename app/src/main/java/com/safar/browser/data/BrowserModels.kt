package com.safar.browser.data

import kotlinx.serialization.Serializable

@Serializable
data class SavedLinkItem(
    val title: String,
    val url: String,
    val archivePath: String? = null,
    val savedAtMillis: Long = 0L
)

enum class SearchEngine(val label: String) {
    GOOGLE("Google"),
    DUCKDUCKGO("DuckDuckGo"),
    BING("Bing"),
    YAHOO("Yahoo");

    companion object {
        fun fromLabel(label: String?): SearchEngine =
            entries.firstOrNull { it.label == label } ?: GOOGLE
    }
}

enum class AppThemeMode(val key: String) {
    SYSTEM("system"),
    LIGHT("light"),
    DARK("dark");

    companion object {
        fun fromKey(key: String?): AppThemeMode =
            entries.firstOrNull { it.key == key } ?: SYSTEM
    }
}

data class BrowserTabState(
    val id: String,
    val isPrivate: Boolean = false,
    val url: String = "",
    val title: String = "علامة تبويب جديدة",
    val progress: Int = 0,
    val loading: Boolean = false,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val offlineArchivePath: String? = null
)

@Serializable
data class QuickAccessItem(
    val id: String,
    val title: String,
    val url: String,
    val iconKey: String = "custom"
) {
    companion object {
        fun defaults(): List<QuickAccessItem> = listOf(
            QuickAccessItem("google", "Google", "https://www.google.com", "google"),
            QuickAccessItem("wikipedia", "Wikipedia", "https://www.wikipedia.org", "wikipedia"),
            QuickAccessItem("amazon", "Amazon", "https://www.amazon.com", "amazon"),
            QuickAccessItem("facebook", "Facebook", "https://www.facebook.com", "facebook"),
            QuickAccessItem("x", "X", "https://x.com", "x"),
            QuickAccessItem("weather", "Weather", "https://www.accuweather.com", "weather")
        )
    }
}

@Serializable
data class SafarBackupPayload(
    val version: Int = 1,
    val exportedAtMillis: Long = 0L,
    val bookmarks: List<SavedLinkItem> = emptyList(),
    val history: List<SavedLinkItem> = emptyList(),
    val savedPages: List<SavedLinkItem> = emptyList(),
    val quickAccess: List<QuickAccessItem> = QuickAccessItem.defaults(),
    val searchEngine: String = SearchEngine.GOOGLE.label,
    val addressAtBottom: Boolean = false,
    val themeMode: String = AppThemeMode.SYSTEM.key,
    val adBlockEnabled: Boolean = false,
    val textZoomPercent: Int = 100
)

@Serializable
data class SavedCredential(
    val id: String,
    val host: String,
    val scheme: String = "https",
    val loginUrl: String,
    val siteTitle: String,
    val username: String,
    val password: String,
    val updatedAtMillis: Long = 0L
)

@Serializable
data class PersonalProfile(
    val fullName: String = "",
    val email: String = "",
    val phone: String = "",
    val address: String = ""
)

enum class ItemsListType {
    BOOKMARKS,
    HISTORY,
    SAVED_PAGES
}
