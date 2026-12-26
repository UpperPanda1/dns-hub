package org.rafee_m.dnshub.ui.screens.adguard

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import org.rafee_m.dnshub.R

/**
 * The editor's text field with line numbers (plan 2026-12-26-adguard-rules-import-export, Task 5).
 *
 * `BasicTextField` with a [TextFieldState] is Compose's newer text field: the text changes in one place, so fast typing can't get
 * out of step, and it scrolls itself. Its [ScrollState] is shared with the numbers beside it, which are only drawn: one number
 * per rule, not per line on the screen, and only those that can be seen.
 * https://developer.android.com/develop/ui/compose/text/user-input
 *
 * @param wrap long lines go on in the next row; otherwise the text scrolls sideways.
 * @param problems the lines (from 1) that can't be stored; their numbers are red. The text below says which and why.
 */
@Composable
internal fun AdGuardRulesTextField(
    state: TextFieldState,
    wrap: Boolean,
    readOnly: Boolean,
    problems: Set<Int>,
    modifier: Modifier = Modifier,
) {
    val style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurface)
    val scroll = rememberScrollState()
    val label = stringResource(R.string.adguard_rules_editor_title)
    // How the text was laid out last; asked again for each drawing, so the numbers move with it.
    var layout by remember { mutableStateOf<() -> TextLayoutResult?>({ null }) }
    Row(modifier.clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainer)) {
        LineNumbers(state, scroll, { layout() }, problems)
        // The space is outside of what scrolls, so a long line never runs into the numbers.
        BoxWithConstraints(Modifier.weight(1f).fillMaxHeight().padding(horizontal = 8.dp, vertical = PADDING)) {
            val sideways = rememberScrollState()
            BasicTextField(
                state = state,
                readOnly = readOnly,
                textStyle = style,
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false),
                lineLimits = TextFieldLineLimits.MultiLine(),
                scrollState = scroll,
                onTextLayout = { result -> layout = result },
                // A name for TalkBack the way Material's fields have it, as text inside: a description on the field itself would
                // be read instead of the rules.
                decorator = { inner -> Box(Modifier.semantics { this.text = AnnotatedString(label) }, propagateMinConstraints = true) { inner() } },
                modifier = (if (wrap) Modifier.width(maxWidth) else Modifier.horizontalScroll(sideways).widthIn(min = maxWidth))
                    .fillMaxHeight(),
            )
        }
    }
}

private val PADDING = 12.dp

@Composable
private fun LineNumbers(state: TextFieldState, scroll: ScrollState, layout: () -> TextLayoutResult?, problems: Set<Int>) {
    val style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurfaceVariant)
    val wrong = MaterialTheme.colorScheme.error
    val measurer = rememberTextMeasurer()
    // Where each line of the text begins; worked out again only when the text changes.
    val starts by remember(state) {
        derivedStateOf {
            val text = state.text
            buildList {
                add(0)
                text.forEachIndexed { index, char -> if (char == '\n') add(index + 1) }
            }
        }
    }
    val digits = starts.size.toString().length.coerceAtLeast(2)
    val width = with(LocalDensity.current) { measurer.measure("0".repeat(digits), style).size.width.toDp() }
    Spacer(
        Modifier
            .padding(start = 8.dp, top = PADDING, bottom = PADDING)
            .width(width)
            .fillMaxHeight()
            .clipToBounds()
            .drawBehind {
                val result = layout() ?: return@drawBehind
                val top = scroll.value.toFloat()
                val first = result.getLineStart(result.getLineForVerticalPosition(top))
                // The line that holds the first visible letter; its number may be above, then it isn't drawn.
                var line = starts.binarySearch(first).let { if (it < 0) -it - 2 else it }.coerceAtLeast(0)
                val length = result.layoutInput.text.length
                while (line < starts.size && starts[line] <= length) {
                    val row = result.getLineForOffset(starts[line])
                    val y = result.getLineTop(row) - top
                    if (y > size.height) break
                    val number = measurer.measure((line + 1).toString(), style.copy(color = if (line + 1 in problems) wrong else style.color))
                    // On the same base line as the rule, though the numbers are smaller, and at the right edge.
                    val shift = result.getLineBaseline(row) - result.getLineTop(row) - number.firstBaseline
                    drawText(number, topLeft = Offset(size.width - number.size.width, y + shift))
                    line++
                }
            },
    )
}
