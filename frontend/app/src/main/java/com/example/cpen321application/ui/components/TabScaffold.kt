package com.example.cpen321application.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

// a white screen with the bottom bar, content gets the padding that keeps it clear of the bar
@Composable
fun TabScaffold(
    selectedTab: BottomTab,
    onTabSelected: (BottomTab) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (PaddingValues) -> Unit
) {
    Scaffold(
        modifier = modifier,
        containerColor = Color.White,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            AppBottomBar(selectedTab = selectedTab, onTabSelected = onTabSelected)
        },
        content = content
    )
}

// a TabScaffold whose content is one scrolling column with the usual spacing
@Composable
fun ScrollingTabScreen(
    selectedTab: BottomTab,
    onTabSelected: (BottomTab) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    TabScaffold(selectedTab = selectedTab, onTabSelected = onTabSelected, modifier = modifier) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            content = content
        )
    }
}

/*  a TabScaffold whose content is one lazy list with the usual spacing. With onRefresh,
    swiping down from the top of the list calls it, and the spinner shows while isRefreshing
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LazyTabScreen(
    selectedTab: BottomTab,
    onTabSelected: (BottomTab) -> Unit,
    modifier: Modifier = Modifier,
    isRefreshing: Boolean = false,
    onRefresh: (() -> Unit)? = null,
    content: LazyListScope.() -> Unit
) {
    TabScaffold(selectedTab = selectedTab, onTabSelected = onTabSelected, modifier = modifier) { innerPadding ->
        val list = @Composable {
            LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxSize(),
                content = content
            )
        }
        val area = Modifier
            .fillMaxSize()
            .padding(innerPadding)
        if (onRefresh == null) {
            Box(modifier = area) { list() }
        } else {
            val pulled = rememberPulledRefresh(isRefreshing)
            PullToRefreshBox(
                isRefreshing = isRefreshing || pulled.showing,
                onRefresh = {
                    pulled.showing = true
                    onRefresh()
                },
                modifier = area
            ) { list() }
        }
    }
}

// shortest time the spinner shows after a pull
private const val MIN_PULL_SPINNER_MS = 600L

private class PulledRefresh {
    var showing by mutableStateOf(false)
}

/*  keeps the spinner up after a pull for at least MIN_PULL_SPINNER_MS and until the refresh
    is done. Without it a refresh that finishes within one frame never shows as refreshing,
    and PullToRefreshBox leaves the spinner stuck where it was let go
 */
@Composable
private fun rememberPulledRefresh(isRefreshing: Boolean): PulledRefresh {
    val pulled = remember { PulledRefresh() }
    val refreshing by rememberUpdatedState(isRefreshing)
    LaunchedEffect(pulled.showing) {
        if (pulled.showing) {
            delay(MIN_PULL_SPINNER_MS)
            snapshotFlow { refreshing }.first { !it }
            pulled.showing = false
        }
    }
    return pulled
}
