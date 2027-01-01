package org.rafee_m.dnshub.viewmodel

import java.util.Locale
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.transformLatest

private const val ZERO = "00:00:00"
private const val SECOND = 1_000L

/**
 * How long Private DNS has been on, "01:02:03", once a second.
 *
 * It only counts. Whether Private DNS is on comes from [active], which Android reports by itself when it changes; until 2027-01-01 each second asked
 * Android's settings four times instead, on the main thread. [transformLatest] stops the counting as soon as [active] has a new value.
 * https://kotlinlang.org/api/kotlinx.coroutines/kotlinx-coroutines-core/kotlinx.coroutines.flow/transform-latest.html
 *
 * @param startTime when it was switched on, asked once each time it goes on; `null` when nobody knows.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun uptime(active: Flow<Boolean>, startTime: () -> Long?, clock: () -> Long = System::currentTimeMillis): Flow<String> =
    active.distinctUntilChanged().transformLatest { on ->
        val start = if (on) startTime() else null
        if (start == null) return@transformLatest emit(ZERO)
        while (true) {
            val passed = (clock() - start).coerceAtLeast(0)
            emit(formatUptime(passed))
            // To the next full second, or the display would fall behind and skip one now and then.
            delay(SECOND - passed % SECOND)
        }
    }

private fun formatUptime(millis: Long): String {
    val seconds = millis / SECOND
    return String.format(Locale.US, "%02d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60)
}
