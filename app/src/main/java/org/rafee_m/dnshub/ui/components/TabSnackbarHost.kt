package org.rafee_m.dnshub.ui.components

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * Where a main tab shows its messages: above the tab bar, whose height includes the system's navigation bar. They stay there while the
 * bar is hidden, so a message doesn't jump when it goes or comes ([steadyTabPadding]). Not the scaffold's own place for it: that is
 * behind the tab bar, which the tabs draw under.
 *
 * @param innerPadding the room the main scaffold keeps for the tab bar.
 */
@Composable
fun TabSnackbarHost(hostState: SnackbarHostState, innerPadding: PaddingValues, modifier: Modifier = Modifier) = SnackbarHost(
    hostState = hostState,
    modifier = modifier.windowInsetsPadding(
        WindowInsets.navigationBars.union(WindowInsets(bottom = innerPadding.calculateBottomPadding())).only(WindowInsetsSides.Bottom),
    ),
)
