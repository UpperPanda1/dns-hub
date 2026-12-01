package org.rafee_m.dnshub.ui.components.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.rafee_m.dnshub.R
import org.rafee_m.dnshub.domain.ApiResult

@Composable
fun LoadingError(
    error: ApiResult<*>,
    onRetry: () -> Unit,
) {
    LoadingError(
        message = when (error) {
            is ApiResult.NetworkFailure -> stringResource(R.string.network_error_please_try_again)
            else -> stringResource(R.string.unknown_error)
        },
        onAction = onRetry,
    )
}

/**
 * The same error card with any [message] and button: for screens whose errors are not an [ApiResult] (AdGuard
 * pages map theirs to their own messages, e.g. "sign in again").
 */
@Composable
fun LoadingError(
    message: String,
    onAction: () -> Unit,
    actionLabel: String = stringResource(R.string.retry),
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = message,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.weight(1f),
            )
            Button(onClick = onAction) {
                Text(actionLabel)
            }
        }
    }
}
