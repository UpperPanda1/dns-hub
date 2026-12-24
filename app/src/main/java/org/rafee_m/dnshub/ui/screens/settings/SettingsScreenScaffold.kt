package org.rafee_m.dnshub.ui.screens.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.rafee_m.dnshub.data.Locales
import org.rafee_m.dnshub.ui.components.refresh.AdnsPullToRefresh
import org.rafee_m.dnshub.ui.theme.pageTitle

/**
 * Tells the tab bar when to hide: away on scrolling down, back on scrolling up and at the top. For `Modifier.nestedScroll` on the
 * list of [scrollState]. Shared by the tabs built on [SettingsScreenScaffold] and Home.
 */
@Composable
internal fun rememberScrollVisibilityConnection(
    scrollState: LazyListState,
    onScrollVisibilityChange: (Boolean) -> Unit,
): NestedScrollConnection {
    val nestedScrollConnection = remember(onScrollVisibilityChange) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                val delta = available.y
                if (delta < -4f) {
                    onScrollVisibilityChange(false)
                } else if (delta > 4f) {
                    onScrollVisibilityChange(true)
                }
                return Offset.Zero
            }
        }
    }

    LaunchedEffect(scrollState) {
        snapshotFlow { scrollState.firstVisibleItemIndex == 0 && scrollState.firstVisibleItemScrollOffset == 0 }
            .collect { isAtTop ->
                if (isAtTop) onScrollVisibilityChange(true)
            }
    }
    return nestedScrollConnection
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreenScaffold(
    onBack: (() -> Unit)?,
    title: String,
    modifier: Modifier = Modifier,
    description: String = "",
    refreshing: Boolean = false,
    onRefresh: (() -> Unit)? = null,
    snackbarHostState: SnackbarHostState? = null,
    floatingActionButton: (@Composable () -> Unit)? = null,
    innerPadding: PaddingValues = PaddingValues(0.dp),
    onScrollVisibilityChange: (Boolean) -> Unit = {},
    showTopBar: Boolean = true,
    scrollState: LazyListState = rememberLazyListState(),
    content: LazyListScope.() -> Unit
) {
    val nestedScrollConnection = rememberScrollVisibilityConnection(scrollState, onScrollVisibilityChange)

    val showAppBarTitle by remember {
        derivedStateOf {
            scrollState.firstVisibleItemIndex > 0
        }
    }

    SettingsScreenLayout(
        title = title,
        onBack = onBack,
        showAppBarTitle = showAppBarTitle,
        modifier = modifier,
        refreshing = refreshing,
        onRefresh = onRefresh,
        snackbarHostState = snackbarHostState,
        showTopBar = showTopBar,
        floatingActionButton = floatingActionButton,
    ) { layoutPadding ->
        LazyColumn(
            state = scrollState,
            modifier = Modifier
                .fillMaxSize()
                .padding(top = layoutPadding.calculateTopPadding())
                .padding(horizontal = 16.dp)
                .nestedScroll(nestedScrollConnection),
            contentPadding = PaddingValues(bottom = layoutPadding.calculateBottomPadding() + innerPadding.calculateBottomPadding() + 24.dp)
        ) {
                item {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.pageTitle,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.padding(top = if (showTopBar) 24.dp else 82.dp),
                    )
                    Spacer(Modifier.height(12.dp))
                }
                if (description.isNotEmpty()) {
                    item {
                        Text(
                            text = description,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(Modifier.height(24.dp))
                    }
                }
            content()
            item { Spacer(Modifier.height(32.dp)) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreenLayout(
    title: String,
    onBack: (() -> Unit)?,
    showAppBarTitle: Boolean,
    modifier: Modifier = Modifier,
    showTopBar: Boolean = true,
    refreshing: Boolean = false,
    onRefresh: (() -> Unit)? = null,
    snackbarHostState: SnackbarHostState? = null,
    floatingActionButton: (@Composable () -> Unit)? = null,
    content: @Composable (PaddingValues) -> Unit,
) {
    val scaffoldContent: @Composable (Modifier) -> Unit = { scaffoldModifier ->
        Scaffold(
            modifier = scaffoldModifier,
            snackbarHost = { snackbarHostState?.let { SnackbarHost(it) } },
            floatingActionButton = { floatingActionButton?.invoke() },
            topBar = {
                if (showTopBar) {
                    TopAppBar(
                        title = {
                            AnimatedVisibility(
                                visible = showAppBarTitle,
                                enter = fadeIn(),
                                exit = fadeOut()
                            ) {
                                Text(
                                    text = title,
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onBackground
                                )
                            }
                        },
                        navigationIcon = {
                            onBack?.let { navigateBack ->
                                IconButton(onClick = navigateBack) {
                                    Icon(
                                        Icons.AutoMirrored.Filled.ArrowBack,
                                        Locales.getString("global", "back"),
                                    )
                                }
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.background
                        )
                    )
                }
            },
            containerColor = MaterialTheme.colorScheme.background,
        ) { innerPadding -> content(innerPadding) }
    }

    if (onRefresh != null) {
        AdnsPullToRefresh(
            refreshing = refreshing,
            onRefresh = onRefresh,
            modifier = modifier,
        ) {
            scaffoldContent(Modifier.fillMaxSize())
        }
    } else {
        scaffoldContent(modifier)
    }
}
