package org.rafee_m.dnshub.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.rafee_m.dnshub.R

/**
 * The first card of a Stats tab: all requests, how many were blocked, and both as lines over time. It takes finished texts and
 * numbers and knows no service; what belongs to one of them (NextDNS's period and device menus) comes through [footer].
 *
 * @param totalCount [blockedCount] `null` while the numbers are on their way.
 * @param details stands under the blocked number, e.g. how it changed.
 * @param caption stands right under the lines, e.g. which time they show.
 * @param onClick [onBlockedClick] make the card, and the blocked number in it, lead somewhere; `null` for a card without that.
 * @param enabled [blockedEnabled] switch the two off for a while. The card keeps its size, which with `null` it wouldn't: a button is
 *   at least 48 dp high.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun TotalQueriesCard(
    totalCount: String?,
    blockedCount: String?,
    totalQueriesPoints: List<Float>,
    blockedQueriesPoints: List<Float>,
    maxQueries: Float,
    modifier: Modifier = Modifier,
    title: String = stringResource(R.string.total_queries),
    isLoading: Boolean = false,
    onClick: (() -> Unit)? = null,
    onBlockedClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    blockedEnabled: Boolean = enabled,
    details: (@Composable () -> Unit)? = null,
    caption: (@Composable () -> Unit)? = null,
    footer: (@Composable () -> Unit)? = null,
) {
    val container = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
    val colors = CardDefaults.cardColors(containerColor = container, disabledContainerColor = container)
    val shape = RoundedCornerShape(20.dp)
    val content: @Composable ColumnScope.() -> Unit = {
        Column(modifier = Modifier.fillMaxWidth().padding(24.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.6f),
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.2.sp,
                    modifier = Modifier.weight(1f),
                )
                if (onClick != null) {
                    // The same arrow as on the cards below that lead somewhere.
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.6f),
                    )
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = totalCount ?: "—",
                style = MaterialTheme.typography.headlineLarge.copy(fontSize = 42.sp, fontWeight = FontWeight.Black),
                color = MaterialTheme.colorScheme.primary.copy(alpha = if (totalCount == null) 0.5f else 1f),
            )
            Spacer(modifier = Modifier.height(8.dp))
            val blockedColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = if (blockedCount == null) 0.3f else 0.7f)
            val blockedText: @Composable () -> Unit = {
                Text(
                    text = blockedCount ?: "—",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = if (blockedCount == null) 0.5f else 1f),
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
            if (onBlockedClick != null) {
                Surface(onClick = onBlockedClick, enabled = blockedEnabled, color = blockedColor, shape = CircleShape, content = blockedText)
            } else {
                Surface(color = blockedColor, shape = CircleShape, content = blockedText)
            }
            details?.let {
                Spacer(modifier = Modifier.height(12.dp))
                it()
            }
            Spacer(modifier = Modifier.height(32.dp))
            Box(modifier = Modifier.fillMaxWidth().height(120.dp)) {
                if (totalQueriesPoints.size >= 2) {
                    WavyLineChart(
                        points = totalQueriesPoints,
                        lineColor = MaterialTheme.colorScheme.primary.copy(alpha = if (isLoading) 0.5f else 1f),
                        strokeWidth = 5.dp,
                        maxY = maxQueries,
                        modifier = Modifier.fillMaxSize(),
                    )
                    WavyLineChart(
                        points = blockedQueriesPoints,
                        lineColor = MaterialTheme.colorScheme.error.copy(alpha = if (isLoading) 0.5f else 1f),
                        strokeWidth = 5.dp,
                        maxY = maxQueries,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else if (isLoading) {
                    CircularWavyProgressIndicator(modifier = Modifier.align(Alignment.Center).size(40.dp))
                }
            }
            caption?.let {
                Spacer(modifier = Modifier.height(12.dp))
                it()
            }
            footer?.let {
                Spacer(modifier = Modifier.height(32.dp))
                it()
            }
        }
    }
    if (onClick != null) {
        Card(onClick = onClick, enabled = enabled, modifier = modifier.fillMaxWidth(), shape = shape, colors = colors, content = content)
    } else {
        Card(modifier = modifier.fillMaxWidth(), shape = shape, colors = colors, content = content)
    }
}
