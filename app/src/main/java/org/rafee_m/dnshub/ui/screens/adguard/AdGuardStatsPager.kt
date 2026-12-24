package org.rafee_m.dnshub.ui.screens.adguard

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.IntOffset
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardStatsPage
import org.rafee_m.dnshub.viewmodel.adguard.parent

// How the Stats tab and the pages on top of it follow each other (plan 2026-12-24-adguard-companies-destinations, Task 4).

/** Where the tab and its two pages are scrolled to. Kept by the caller: a look at the Logs tab must not lose the place. */
class AdGuardStatsScroll(val tab: LazyListState, val companies: LazyListState, val destinations: LazyListState)

@Composable
fun rememberAdGuardStatsScroll(): AdGuardStatsScroll {
    val tab = rememberLazyListState()
    val companies = rememberLazyListState()
    val destinations = rememberLazyListState()
    return remember(tab, companies, destinations) { AdGuardStatsScroll(tab, companies, destinations) }
}

internal fun AdGuardStatsScroll.of(page: AdGuardStatsPage): LazyListState = when (page) {
    is AdGuardStatsPage.Companies -> companies
    AdGuardStatsPage.Destinations -> destinations
}

/** Moves between the tab and its pages like the NextDNS Stats tab between its cards and their details. */
@Composable
internal fun AdGuardStatsPager(page: AdGuardStatsPage?, content: @Composable (AdGuardStatsPage?) -> Unit) = AnimatedContent(
    targetState = page,
    transitionSpec = {
        val deeper = initialState == null || targetState?.parent == initialState
        val (from, to) = if (deeper) 0.92f to 1.08f else 1.08f to 0.92f
        val enter = fadeIn(tween(220, delayMillis = 90)) + scaleIn(tween(300), initialScale = from)
        val leave = fadeOut(tween(90)) + scaleOut(tween(300), targetScale = to)
        val slide = tween<IntOffset>(300, easing = FastOutSlowInEasing)
        val transform = if (deeper) {
            (enter + slideIntoContainer(AnimatedContentTransitionScope.SlideDirection.Up, slide) { it / 8 }) togetherWith leave
        } else {
            enter togetherWith (leave + slideOutOfContainer(AnimatedContentTransitionScope.SlideDirection.Down, slide) { it / 8 })
        }
        transform.using(SizeTransform(clip = false))
    },
    label = "AdGuardStatsPageTransition",
    content = { content(it) },
)
