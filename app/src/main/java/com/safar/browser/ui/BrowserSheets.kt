package com.safar.browser.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloseFullscreen
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DesktopWindows
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.FindInPage
import androidx.compose.material.icons.outlined.FormatSize
import androidx.compose.material.icons.outlined.HighlightOff
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.Tab
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.outlined.ZoomIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.safar.browser.R
import com.safar.browser.data.BrowserTabState
import kotlin.math.roundToInt

@Composable
fun TabsOverviewOverlay(
    tabs: List<BrowserTabState>,
    activeIndex: Int,
    thumbnails: Map<String, ImageBitmap>,
    onDismiss: () -> Unit,
    onSelectTab: (Int) -> Unit,
    onCloseTab: (Int) -> Unit,
    onNewTab: (Boolean) -> Unit,
    onCloseAllTabs: () -> Unit
) {
    var showTabOptions by remember { mutableStateOf(false) }
    var isSearching by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    val indexedTabs = remember(tabs, searchQuery) {
        val needle = searchQuery.trim().lowercase()
        tabs.mapIndexedNotNull { index, tab ->
            if (needle.isEmpty() ||
                tab.title.lowercase().contains(needle) ||
                tab.url.lowercase().contains(needle)
            ) {
                index to tab
            } else {
                null
            }
        }
    }

    LaunchedEffect(Unit) {
        if (activeIndex in tabs.indices && searchQuery.isBlank()) {
            listState.scrollToItem(activeIndex)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xC2525252))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
        ) {
            // Top bar matching reference: Back chevron + "علامات تبويب" on right (RTL), Search + 3-dots on left
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .padding(horizontal = 4.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
            ) {
                IconButton(
                    onClick = {
                        if (isSearching) {
                            isSearching = false
                            searchQuery = ""
                        } else {
                            onDismiss()
                        }
                    },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("tabs_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                        contentDescription = stringResource(R.string.cd_navigate_up),
                        tint = Color.White,
                        modifier = Modifier.size(28.dp)
                    )
                }

                if (isSearching) {
                    Box(
                        contentAlignment = Alignment.CenterStart,
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(20.dp))
                            .background(Color.White.copy(alpha = 0.18f))
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        if (searchQuery.isEmpty()) {
                            Text(
                                text = stringResource(R.string.tabs_search_hint),
                                color = Color.White.copy(alpha = 0.7f),
                                fontSize = 15.sp,
                                maxLines = 1
                            )
                        }
                        BasicTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            singleLine = true,
                            textStyle = TextStyle(
                                color = Color.White,
                                fontSize = 15.sp
                            ),
                            cursorBrush = SolidColor(Color.White),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("tabs_search_input")
                        )
                    }
                    if (searchQuery.isNotEmpty()) {
                        IconButton(
                            onClick = { searchQuery = "" },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = stringResource(R.string.cd_clear_text),
                                tint = Color.White
                            )
                        }
                    }
                } else {
                    Text(
                        text = stringResource(R.string.tabs_screen_title),
                        color = Color.White,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 4.dp)
                    )
                    IconButton(
                        onClick = { isSearching = true },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("tabs_search_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Search,
                            contentDescription = stringResource(R.string.cd_search_tabs),
                            tint = Color.White,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }

                Box {
                    IconButton(
                        onClick = { showTabOptions = true },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("tabs_options_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.MoreVert,
                            contentDescription = stringResource(R.string.cd_options),
                            tint = Color.White,
                            modifier = Modifier.size(24.dp)
                        )
                    }

                    DropdownMenu(
                        expanded = showTabOptions,
                        onDismissRequest = { showTabOptions = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.action_new_tab)) },
                            leadingIcon = { Icon(Icons.Outlined.Add, contentDescription = null) },
                            onClick = {
                                showTabOptions = false
                                onDismiss()
                                onNewTab(false)
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.action_open_private_tab)) },
                            leadingIcon = { Icon(Icons.Outlined.VisibilityOff, contentDescription = null) },
                            onClick = {
                                showTabOptions = false
                                onDismiss()
                                onNewTab(true)
                            },
                            modifier = Modifier.testTag("open_private_tab_option")
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.action_close_all_tabs)) },
                            leadingIcon = { Icon(Icons.Outlined.CloseFullscreen, contentDescription = null) },
                            onClick = {
                                showTabOptions = false
                                onDismiss()
                                onCloseAllTabs()
                            },
                            modifier = Modifier.testTag("close_all_tabs_option")
                        )
                    }
                }
            }

            // Centered vertical list of large rounded preview cards
            LazyColumn(
                state = listState,
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(20.dp),
                contentPadding = PaddingValues(top = 12.dp, bottom = 24.dp),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                items(indexedTabs, key = { (_, tab) -> tab.id }) { (originalIndex, tab) ->
                    val isSelected = originalIndex == activeIndex
                    val cardSurfaceColor = if (tab.isPrivate) Color(0xFF282534) else Color.White
                    val cardContentColor = if (tab.isPrivate) Color.White else Color(0xFF1A1C1E)
                    val thumbnail = thumbnails[tab.id]

                    Surface(
                        shape = RoundedCornerShape(26.dp),
                        color = cardSurfaceColor,
                        shadowElevation = 10.dp,
                        border = if (isSelected) {
                            BorderStroke(2.5.dp, MaterialTheme.colorScheme.primary)
                        } else {
                            BorderStroke(0.5.dp, Color.White.copy(alpha = 0.25f))
                        },
                        modifier = Modifier
                            .fillMaxWidth(0.76f)
                            .widthIn(max = 320.dp)
                            .aspectRatio(0.86f)
                            .clip(RoundedCornerShape(26.dp))
                            .clickable {
                                onSelectTab(originalIndex)
                                onDismiss()
                            }
                            .testTag("tab_card_$originalIndex")
                    ) {
                        Column(modifier = Modifier.fillMaxSize()) {
                            // Card header: title + close X
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .padding(start = 16.dp, end = 4.dp)
                            ) {
                                if (tab.isPrivate) {
                                    Icon(
                                        imageVector = Icons.Outlined.VisibilityOff,
                                        contentDescription = null,
                                        tint = Color(0xFFD0BCFF),
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                }
                                Text(
                                    text = tab.title.ifBlank {
                                        tab.url.ifBlank { stringResource(R.string.start_page_label) }
                                    },
                                    color = cardContentColor,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = { onCloseTab(originalIndex) },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("close_tab_button_$originalIndex")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Close,
                                        contentDescription = stringResource(R.string.cd_close),
                                        tint = cardContentColor,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }

                            HorizontalDivider(
                                thickness = 0.5.dp,
                                color = cardContentColor.copy(alpha = 0.12f)
                            )

                            // Live webpage thumbnail or clean miniature preview
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                            ) {
                                if (thumbnail != null && tab.url.isNotEmpty()) {
                                    Image(
                                        bitmap = thumbnail,
                                        contentDescription = tab.title,
                                        contentScale = ContentScale.Crop,
                                        alignment = Alignment.TopCenter,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else if (tab.url.isEmpty()) {
                                    MiniStartPagePreview(isPrivate = tab.isPrivate)
                                } else {
                                    MiniUrlPagePreview(
                                        url = tab.url,
                                        isPrivate = tab.isPrivate
                                    )
                                }

                                if (tab.loading && tab.progress in 1..99) {
                                    LinearProgressIndicator(
                                        progress = { tab.progress / 100f },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(2.dp)
                                            .align(Alignment.TopCenter)
                                    )
                                }

                                if (tab.isPrivate) {
                                    Surface(
                                        color = Color(0xCC3B2E58),
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier
                                            .align(Alignment.BottomStart)
                                            .padding(10.dp)
                                    ) {
                                        Text(
                                            text = stringResource(R.string.tabs_private_badge),
                                            color = Color.White,
                                            fontSize = 11.sp,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Dark bottom bar: Secret Mode toggle & New Tab
            Surface(
                color = Color(0xEB222222),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .heightIn(min = 58.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .clickable {
                                onDismiss()
                                onNewTab(true)
                            }
                            .padding(horizontal = 10.dp, vertical = 10.dp)
                            .testTag("new_private_tab_button")
                    ) {
                        Text(
                            text = stringResource(R.string.tabs_enable_private_mode),
                            color = Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            textAlign = TextAlign.Center,
                            lineHeight = 19.sp
                        )
                    }

                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .clickable {
                                onDismiss()
                                onNewTab(false)
                            }
                            .padding(horizontal = 10.dp, vertical = 10.dp)
                            .testTag("new_tab_button")
                    ) {
                        Text(
                            text = stringResource(R.string.tabs_new_tab_action),
                            color = Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            textAlign = TextAlign.Center,
                            lineHeight = 19.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniStartPagePreview(isPrivate: Boolean) {
    val bg = if (isPrivate) Color(0xFF1F1D29) else Color(0xFFF9FAFB)
    val fg = if (isPrivate) Color.White else Color(0xFF33363A)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .fillMaxSize()
            .background(bg)
            .padding(20.dp)
    ) {
        Surface(
            color = if (isPrivate) Color(0xFF322F42) else Color.White,
            shape = RoundedCornerShape(18.dp),
            shadowElevation = 2.dp,
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 12.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Search,
                    contentDescription = null,
                    tint = fg.copy(alpha = 0.6f),
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.address_hint),
                    color = fg.copy(alpha = 0.6f),
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(modifier = Modifier.height(24.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val dotColors = listOf(
                Color(0xFF4285F4),
                Color(0xFFEA4335),
                Color(0xFFFBBC05),
                Color(0xFF34A853)
            )
            dotColors.forEach { dot ->
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(dot.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(dot)
                    )
                }
            }
        }
    }
}

@Composable
private fun MiniUrlPagePreview(
    url: String,
    isPrivate: Boolean
) {
    val bg = if (isPrivate) Color(0xFF1F1D29) else Color(0xFFFAFAFC)
    val fg = if (isPrivate) Color.White else Color(0xFF202124)
    val hostLabel = remember(url) {
        runCatching { android.net.Uri.parse(url).host?.removePrefix("www.") }.getOrNull() ?: url
    }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .fillMaxSize()
            .background(bg)
            .padding(20.dp)
    ) {
        Icon(
            imageVector = if (url.startsWith("https://", ignoreCase = true)) {
                Icons.Outlined.Lock
            } else {
                Icons.Outlined.Public
            },
            contentDescription = null,
            tint = fg.copy(alpha = 0.45f),
            modifier = Modifier.size(34.dp)
        )
        Spacer(modifier = Modifier.height(10.dp))
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Text(
                text = hostLabel,
                color = fg.copy(alpha = 0.78f),
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
fun MainMenuPopup(
    hasActivePage: Boolean,
    isDark: Boolean,
    desktopMode: Boolean,
    adBlockEnabled: Boolean,
    onDismiss: () -> Unit,
    onDownloads: () -> Unit,
    onPreviousPages: () -> Unit,
    onSavedPages: () -> Unit,
    onAddPageTo: () -> Unit,
    onShare: () -> Unit,
    onToggleTheme: () -> Unit,
    onAdBlockers: () -> Unit,
    onFindOnPage: () -> Unit,
    onToggleDesktop: () -> Unit,
    onTextSize: () -> Unit,
    onZoom: () -> Unit,
    onAddons: () -> Unit,
    onCloseBrowser: () -> Unit,
    onPrintPdf: () -> Unit,
    onSettings: () -> Unit
) {
    Box(
        contentAlignment = Alignment.BottomCenter,
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.25f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surface,
            shadowElevation = 14.dp,
            tonalElevation = 0.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 10.dp)
                .navigationBarsPadding()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 18.dp)
            ) {
                // Row 1 (RTL: right to left)
                Row(modifier = Modifier.fillMaxWidth()) {
                    PopupMenuGridItem(
                        icon = Icons.Outlined.Download,
                        label = stringResource(R.string.menu_downloads),
                        enabled = true,
                        testTag = "menu_downloads",
                        modifier = Modifier.weight(1f),
                        onClick = { onDismiss(); onDownloads() }
                    )
                    PopupMenuGridItem(
                        icon = Icons.Outlined.Schedule,
                        label = stringResource(R.string.menu_previous_pages),
                        enabled = true,
                        testTag = "menu_history",
                        modifier = Modifier.weight(1f),
                        onClick = { onDismiss(); onPreviousPages() }
                    )
                    PopupMenuGridItem(
                        icon = Icons.Outlined.Public,
                        label = stringResource(R.string.menu_saved_pages),
                        enabled = true,
                        testTag = "menu_saved_pages",
                        modifier = Modifier.weight(1f),
                        onClick = { onDismiss(); onSavedPages() }
                    )
                    PopupMenuGridItem(
                        icon = Icons.Outlined.Add,
                        label = stringResource(R.string.menu_add_page_to),
                        enabled = hasActivePage,
                        testTag = "menu_add_page_to",
                        modifier = Modifier.weight(1f),
                        onClick = { onDismiss(); onAddPageTo() }
                    )
                }

                // Row 2 (RTL: right to left)
                Row(modifier = Modifier.fillMaxWidth()) {
                    PopupMenuGridItem(
                        icon = Icons.Outlined.Share,
                        label = stringResource(R.string.menu_share),
                        enabled = hasActivePage,
                        testTag = "menu_share",
                        modifier = Modifier.weight(1f),
                        onClick = { onDismiss(); onShare() }
                    )
                    PopupMenuGridItem(
                        icon = Icons.Outlined.DarkMode,
                        label = stringResource(R.string.menu_dark_mode),
                        enabled = true,
                        isActive = isDark,
                        testTag = "menu_theme_toggle",
                        modifier = Modifier.weight(1f),
                        onClick = { onDismiss(); onToggleTheme() }
                    )
                    PopupMenuGridItem(
                        icon = Icons.Outlined.Shield,
                        label = stringResource(R.string.menu_ad_blockers),
                        enabled = true,
                        isActive = adBlockEnabled,
                        testTag = "menu_ad_blockers",
                        modifier = Modifier.weight(1f),
                        onClick = { onDismiss(); onAdBlockers() }
                    )
                    PopupMenuGridItem(
                        icon = Icons.Outlined.FindInPage,
                        label = stringResource(R.string.menu_find_on_page),
                        enabled = hasActivePage,
                        testTag = "menu_find_in_page",
                        modifier = Modifier.weight(1f),
                        onClick = { onDismiss(); onFindOnPage() }
                    )
                }

                // Row 3 (RTL: right to left)
                Row(modifier = Modifier.fillMaxWidth()) {
                    PopupMenuGridItem(
                        icon = Icons.Outlined.DesktopWindows,
                        label = stringResource(R.string.menu_desktop_site),
                        enabled = hasActivePage,
                        isActive = desktopMode,
                        testTag = "menu_desktop_mode",
                        modifier = Modifier.weight(1f),
                        onClick = { onDismiss(); onToggleDesktop() }
                    )
                    PopupMenuGridItem(
                        icon = Icons.Outlined.FormatSize,
                        label = stringResource(R.string.menu_text_size),
                        enabled = hasActivePage,
                        testTag = "menu_text_size",
                        modifier = Modifier.weight(1f),
                        onClick = { onDismiss(); onTextSize() }
                    )
                    PopupMenuGridItem(
                        icon = Icons.Outlined.ZoomIn,
                        label = stringResource(R.string.menu_zoom),
                        enabled = hasActivePage,
                        testTag = "menu_zoom",
                        modifier = Modifier.weight(1f),
                        onClick = { onDismiss(); onZoom() }
                    )
                    PopupMenuGridItem(
                        icon = Icons.Outlined.Extension,
                        label = stringResource(R.string.menu_addons),
                        enabled = true,
                        testTag = "menu_addons",
                        modifier = Modifier.weight(1f),
                        onClick = { onDismiss(); onAddons() }
                    )
                }

                // Row 4 (RTL: 3 items right-to-left + 1 empty slot on far left)
                Row(modifier = Modifier.fillMaxWidth()) {
                    PopupMenuGridItem(
                        icon = Icons.Outlined.HighlightOff,
                        label = stringResource(R.string.menu_close_browser),
                        enabled = true,
                        testTag = "menu_close_browser",
                        modifier = Modifier.weight(1f),
                        onClick = { onDismiss(); onCloseBrowser() }
                    )
                    PopupMenuGridItem(
                        icon = Icons.Outlined.Print,
                        label = stringResource(R.string.menu_print_pdf),
                        enabled = hasActivePage,
                        testTag = "menu_print_pdf",
                        modifier = Modifier.weight(1f),
                        onClick = { onDismiss(); onPrintPdf() }
                    )
                    PopupMenuGridItem(
                        icon = Icons.Outlined.Settings,
                        label = stringResource(R.string.menu_settings),
                        enabled = true,
                        testTag = "menu_settings",
                        modifier = Modifier.weight(1f),
                        onClick = { onDismiss(); onSettings() }
                    )
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun PopupMenuGridItem(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    testTag: String,
    modifier: Modifier = Modifier,
    isActive: Boolean = false,
    onClick: () -> Unit
) {
    val contentColor = when {
        !enabled -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.32f)
        isActive -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurface
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Top,
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .minimumInteractiveComponentSize()
            .padding(vertical = 6.dp, horizontal = 2.dp)
            .testTag(testTag)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = contentColor,
            modifier = Modifier.size(25.dp)
        )
        Spacer(modifier = Modifier.height(7.dp))
        Text(
            text = label,
            color = contentColor,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            fontSize = 11.5.sp,
            lineHeight = 14.sp
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PageActionsBottomSheet(
    desktopMode: Boolean,
    onDismiss: () -> Unit,
    onAddBookmark: () -> Unit,
    onSavePage: () -> Unit,
    onSaveCredentials: () -> Unit,
    onFindInPage: () -> Unit,
    onToggleDesktop: (Boolean) -> Unit,
    onCopyLink: () -> Unit,
    onShareLink: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 12.dp)
        ) {
            ListItem(
                headlineContent = { Text(stringResource(R.string.action_add_bookmark)) },
                leadingContent = { Icon(Icons.Outlined.StarOutline, contentDescription = null) },
                modifier = Modifier
                    .clickable { onDismiss(); onAddBookmark() }
                    .testTag("page_action_bookmark")
            )
            ListItem(
                headlineContent = { Text(stringResource(R.string.action_save_page_link)) },
                leadingContent = { Icon(Icons.Outlined.BookmarkAdd, contentDescription = null) },
                modifier = Modifier
                    .clickable { onDismiss(); onSavePage() }
                    .testTag("page_action_save")
            )
            ListItem(
                headlineContent = { Text(stringResource(R.string.action_save_site_credentials)) },
                leadingContent = { Icon(Icons.Outlined.Key, contentDescription = null) },
                modifier = Modifier
                    .clickable { onDismiss(); onSaveCredentials() }
                    .testTag("page_action_save_credentials")
            )
            ListItem(
                headlineContent = { Text(stringResource(R.string.action_find_inside_page)) },
                leadingContent = { Icon(Icons.Outlined.Search, contentDescription = null) },
                modifier = Modifier
                    .clickable { onDismiss(); onFindInPage() }
                    .testTag("page_action_find")
            )
            ListItem(
                headlineContent = { Text(stringResource(R.string.action_desktop_site)) },
                leadingContent = { Icon(Icons.Outlined.DesktopWindows, contentDescription = null) },
                trailingContent = {
                    Switch(
                        checked = desktopMode,
                        onCheckedChange = { enabled ->
                            onDismiss()
                            onToggleDesktop(enabled)
                        },
                        modifier = Modifier.testTag("page_action_desktop_switch")
                    )
                },
                modifier = Modifier
                    .clickable {
                        onDismiss()
                        onToggleDesktop(!desktopMode)
                    }
                    .testTag("page_action_desktop")
            )
            ListItem(
                headlineContent = { Text(stringResource(R.string.action_copy_link)) },
                leadingContent = { Icon(Icons.Outlined.ContentCopy, contentDescription = null) },
                modifier = Modifier
                    .clickable { onDismiss(); onCopyLink() }
                    .testTag("page_action_copy")
            )
            ListItem(
                headlineContent = { Text(stringResource(R.string.action_share_link)) },
                leadingContent = { Icon(Icons.Outlined.Share, contentDescription = null) },
                modifier = Modifier
                    .clickable { onDismiss(); onShareLink() }
                    .testTag("page_action_share")
            )
        }
    }
}

@Composable
fun SiteInfoDialog(
    url: String,
    onDismiss: () -> Unit
) {
    val isSecure = url.startsWith("https://", ignoreCase = true)
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = if (isSecure) Icons.Outlined.Lock else Icons.Outlined.WarningAmber,
                contentDescription = null
            )
        },
        title = {
            Text(
                text = stringResource(
                    if (isSecure) R.string.site_secure_title else R.string.site_insecure_title
                )
            )
        },
        text = {
            Text(
                text = when {
                    url.isEmpty() -> stringResource(R.string.site_home_message)
                    isSecure -> stringResource(R.string.site_secure_message)
                    else -> stringResource(R.string.site_insecure_message)
                }
            )
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("site_info_close_button")
            ) {
                Text(stringResource(R.string.close_button))
            }
        }
    )
}

@Composable
fun AddPageToDialog(
    onDismiss: () -> Unit,
    onAddBookmark: () -> Unit,
    onSavePage: () -> Unit,
    onAddToQuickAccess: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.menu_add_page_to)) },
        text = {
            Column {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.bookmarks_title)) },
                    leadingContent = { Icon(Icons.Outlined.StarOutline, contentDescription = null) },
                    modifier = Modifier.clickable { onDismiss(); onAddBookmark() }
                )
                ListItem(
                    headlineContent = { Text(stringResource(R.string.saved_pages_title)) },
                    leadingContent = { Icon(Icons.Outlined.BookmarkAdd, contentDescription = null) },
                    modifier = Modifier.clickable { onDismiss(); onSavePage() }
                )
                ListItem(
                    headlineContent = { Text(stringResource(R.string.add_to_quick_access)) },
                    leadingContent = { Icon(Icons.Outlined.AddCircleOutline, contentDescription = null) },
                    modifier = Modifier.clickable { onDismiss(); onAddToQuickAccess() }
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.close_button))
            }
        }
    )
}

@Composable
fun AdBlockerDialog(
    enabled: Boolean,
    onDismiss: () -> Unit,
    onToggle: (Boolean) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Outlined.Shield, contentDescription = null) },
        title = { Text(stringResource(R.string.ad_blocker_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = stringResource(R.string.ad_blocker_toggle),
                        modifier = Modifier.weight(1f)
                    )
                    Switch(
                        checked = enabled,
                        onCheckedChange = onToggle,
                        modifier = Modifier.testTag("ad_blocker_switch")
                    )
                }
                Text(
                    text = stringResource(R.string.ad_blocker_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.close_button))
            }
        }
    )
}

@Composable
fun TextSizeDialog(
    percent: Int,
    onDismiss: () -> Unit,
    onPercentChange: (Int) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Outlined.FormatSize, contentDescription = null) },
        title = { Text(stringResource(R.string.text_size_title, percent)) },
        text = {
            Column {
                Slider(
                    value = percent.toFloat(),
                    onValueChange = { raw ->
                        val stepped = (raw / 5f).roundToInt() * 5
                        if (stepped != percent) {
                            onPercentChange(stepped)
                        }
                    },
                    valueRange = 50f..200f
                )
            }
        },
        dismissButton = {
            TextButton(onClick = { onPercentChange(100) }) {
                Text(stringResource(R.string.zoom_reset))
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) {
                Text(stringResource(R.string.close_button))
            }
        }
    )
}

@Composable
fun ZoomDialog(
    onDismiss: () -> Unit,
    onZoomIn: () -> Unit,
    onZoomOut: () -> Unit,
    onResetTextZoom: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Outlined.ZoomIn, contentDescription = null) },
        title = { Text(stringResource(R.string.zoom_title)) },
        text = {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedButton(
                    onClick = onZoomOut,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(stringResource(R.string.zoom_out))
                }
                FilledTonalButton(
                    onClick = onZoomIn,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(stringResource(R.string.zoom_in))
                }
            }
        },
        dismissButton = {
            TextButton(onClick = { onResetTextZoom(); onDismiss() }) {
                Text(stringResource(R.string.zoom_reset))
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.close_button))
            }
        }
    )
}

@Composable
fun AddonsDialog(
    hasActivePage: Boolean,
    adBlockEnabled: Boolean,
    onDismiss: () -> Unit,
    onNewTab: () -> Unit,
    onNewPrivateTab: () -> Unit,
    onOpenPasswords: () -> Unit,
    onCopyLink: () -> Unit,
    onOpenAdBlocker: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Outlined.Extension, contentDescription = null) },
        title = { Text(stringResource(R.string.addons_title)) },
        text = {
            Column {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.personal_data_title)) },
                    leadingContent = { Icon(Icons.Outlined.Key, contentDescription = null) },
                    modifier = Modifier
                        .clickable { onDismiss(); onOpenPasswords() }
                        .testTag("addons_personal_data")
                )
                ListItem(
                    headlineContent = { Text(stringResource(R.string.action_new_tab)) },
                    leadingContent = { Icon(Icons.Outlined.Add, contentDescription = null) },
                    modifier = Modifier.clickable { onDismiss(); onNewTab() }
                )
                ListItem(
                    headlineContent = { Text(stringResource(R.string.action_private_tab)) },
                    leadingContent = { Icon(Icons.Outlined.VisibilityOff, contentDescription = null) },
                    modifier = Modifier.clickable { onDismiss(); onNewPrivateTab() }
                )
                if (hasActivePage) {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.action_copy_link)) },
                        leadingContent = { Icon(Icons.Outlined.ContentCopy, contentDescription = null) },
                        modifier = Modifier.clickable { onDismiss(); onCopyLink() }
                    )
                }
                ListItem(
                    headlineContent = { Text(stringResource(R.string.menu_ad_blockers)) },
                    supportingContent = {
                        Text(if (adBlockEnabled) stringResource(R.string.quick_access_done) else "")
                    },
                    leadingContent = { Icon(Icons.Outlined.Shield, contentDescription = null) },
                    modifier = Modifier.clickable { onDismiss(); onOpenAdBlocker() }
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.close_button))
            }
        }
    )
}

@Composable
fun LinkContextMenuDialog(
    url: String,
    onDismiss: () -> Unit,
    onOpenInNewTab: () -> Unit,
    onOpenInPrivateTab: () -> Unit,
    onCopyLink: () -> Unit,
    onShareLink: () -> Unit,
    onEditShortcuts: (() -> Unit)? = null,
    onDeleteShortcut: (() -> Unit)? = null
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Text(
                    text = url,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleSmall
                )
            }
        },
        text = {
            Column {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.link_open_new_tab)) },
                    leadingContent = { Icon(Icons.Outlined.Tab, contentDescription = null) },
                    modifier = Modifier
                        .clickable { onDismiss(); onOpenInNewTab() }
                        .testTag("link_ctx_new_tab")
                )
                ListItem(
                    headlineContent = { Text(stringResource(R.string.link_open_private_tab)) },
                    leadingContent = { Icon(Icons.Outlined.VisibilityOff, contentDescription = null) },
                    modifier = Modifier
                        .clickable { onDismiss(); onOpenInPrivateTab() }
                        .testTag("link_ctx_private_tab")
                )
                if (onEditShortcuts != null) {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.shortcut_reorder_action)) },
                        leadingContent = { Icon(Icons.Outlined.SwapHoriz, contentDescription = null) },
                        modifier = Modifier
                            .clickable { onDismiss(); onEditShortcuts() }
                            .testTag("link_ctx_reorder")
                    )
                }
                if (onDeleteShortcut != null) {
                    ListItem(
                        headlineContent = {
                            Text(
                                text = stringResource(R.string.shortcut_delete_action),
                                color = MaterialTheme.colorScheme.error
                            )
                        },
                        leadingContent = {
                            Icon(
                                imageVector = Icons.Outlined.Delete,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error
                            )
                        },
                        modifier = Modifier
                            .clickable { onDismiss(); onDeleteShortcut() }
                            .testTag("link_ctx_delete")
                    )
                }
                ListItem(
                    headlineContent = { Text(stringResource(R.string.action_copy_link)) },
                    leadingContent = { Icon(Icons.Outlined.ContentCopy, contentDescription = null) },
                    modifier = Modifier
                        .clickable { onDismiss(); onCopyLink() }
                        .testTag("link_ctx_copy")
                )
                ListItem(
                    headlineContent = { Text(stringResource(R.string.action_share_link)) },
                    leadingContent = { Icon(Icons.Outlined.Share, contentDescription = null) },
                    modifier = Modifier
                        .clickable { onDismiss(); onShareLink() }
                        .testTag("link_ctx_share")
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.close_button))
            }
        }
    )
}

@Composable
fun SaveCredentialPromptCard(
    prompt: PendingCredentialSave,
    onSave: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    var revealPassword by remember(prompt) { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 10.dp,
        tonalElevation = 2.dp,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = Icons.Outlined.Key,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(
                            if (prompt.isUpdate) {
                                R.string.prompt_update_password_title
                            } else {
                                R.string.prompt_save_password_title
                            }
                        ),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        Text(
                            text = prompt.host,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    if (prompt.username.isNotBlank()) {
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            Text(
                                text = prompt.username,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        Text(
                            text = if (revealPassword) {
                                prompt.password
                            } else {
                                "•".repeat(prompt.password.length.coerceIn(6, 12))
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                IconButton(
                    onClick = { revealPassword = !revealPassword },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("save_prompt_reveal_button")
                ) {
                    Icon(
                        imageVector = if (revealPassword) {
                            Icons.Outlined.VisibilityOff
                        } else {
                            Icons.Outlined.Visibility
                        },
                        contentDescription = stringResource(
                            if (revealPassword) R.string.cd_hide_password else R.string.cd_show_password
                        )
                    )
                }
            }

            Row(
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("save_prompt_dismiss_button")
                ) {
                    Text(stringResource(R.string.prompt_dont_save_button))
                }
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    onClick = onSave,
                    modifier = Modifier.testTag("save_prompt_confirm_button")
                ) {
                    Text(stringResource(R.string.prompt_save_button))
                }
            }
        }
    }
}
