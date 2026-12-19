package org.rafee_m.dnshub.ui.components

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import org.rafee_m.dnshub.ui.theme.AdnsTheme

// A round badge with the first letter of a name, in one of three theme colour pairs chosen by the name, so the same
// name always gets the same colour. ADNS drew it inline as the favicon fallback of `ListIconView`; moved here
// unchanged (plan 2026-12-19-adguard-parental, Task 4) so AdGuard's service list uses it too: the owner chose letter
// badges for AdGuard services instead of their icons (D13), and no remote icon is loaded (AG-22).

/**
 * The first letter or digit of [name] (after leading `.`/`*`, as in ADNS), upper-cased; "?" when there is none.
 * Decorative: the row next to it says the name, so it has no content description of its own.
 */
@Composable
fun LetterBadge(name: String, modifier: Modifier = Modifier) {
    val letter = remember(name) {
        name.trimStart { it == '.' || it == '*' }.firstOrNull()?.uppercaseChar()?.toString() ?: "?"
    }
    val colors = listOf(
        MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer,
        MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer,
        MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer,
    )
    // abs of the remainder, not remainder of abs: the same colour as ADNS for every name, and never negative (abs of
    // Int.MIN_VALUE is still negative; Slice 8.7 review, finding 7).
    val index = remember(name) { abs(name.hashCode() % colors.size) }
    val (backgroundColor, textColor) = colors[index]
    BoxWithConstraints(modifier = modifier, contentAlignment = Alignment.Center) {
        val size = minOf(maxWidth, maxHeight)
        Box(
            modifier = Modifier.fillMaxSize().background(color = backgroundColor, shape = CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(text = letter, fontSize = (size.value * 0.6f).sp, color = textColor)
        }
    }
}

@Preview(name = "Letter badge · light", showBackground = true)
@Preview(name = "Letter badge · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun LetterBadgePreview() = AdnsTheme {
    LetterBadge("ChatGPT", Modifier.size(40.dp))
}
