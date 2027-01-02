package org.rafee_m.dnshub.viewmodel

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeoutOrNull
import org.rafee_m.dnshub.data.activation.ShizukuGateway

/** How long the helper may take. `pm grant` itself needs about a second; the time without an answer is what this ends. */
internal const val SHIZUKU_GRANT_TIMEOUT_MILLIS = 30_000L

/**
 * Gets the permission to change Private DNS through Shizuku, and says where it is.
 *
 * One coroutine from the question to the result, instead of callbacks that remember in fields how far they are: when the user leaves the
 * page, cancelling it ends whatever it waits for, and the next attempt starts from the beginning.
 * https://developer.android.com/kotlin/flow
 *
 * @param permissionGranted reads the permission from Android. It alone decides: the helper can fail although the permission is there (an
 *   attempt before this one gave it), and say nothing although it isn't (some manufacturers' Android).
 */
fun shizukuActivation(
    gateway: ShizukuGateway,
    permissionGranted: () -> Boolean,
): Flow<PermissionAcquisitionState> = flow {
    emit(PermissionAcquisitionState.RequestingShizuku)
    val access = if (gateway.isRunning()) attempt { gateway.requestAccess() } else null
    when (access) {
        null -> emit(PermissionAcquisitionState.ShizukuUnavailable)
        false -> emit(PermissionAcquisitionState.Denied)
        true -> {
            emit(PermissionAcquisitionState.Granting)
            withTimeoutOrNull(SHIZUKU_GRANT_TIMEOUT_MILLIS) { attempt { gateway.grantSecureSettings() } }
            emit(if (permissionGranted()) PermissionAcquisitionState.Granted else PermissionAcquisitionState.Failed)
        }
    }
}

/**
 * `null` when Shizuku fails. Any exception, because Shizuku passes on whatever went wrong in its own process; only the cancellation goes
 * on, or a page that is gone would be told that it failed.
 */
private suspend fun <T : Any> attempt(call: suspend () -> T): T? = try {
    call()
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (_: Exception) {
    null
}
