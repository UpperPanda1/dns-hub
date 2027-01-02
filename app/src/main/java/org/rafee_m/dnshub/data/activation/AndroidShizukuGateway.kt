package org.rafee_m.dnshub.data.activation

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import android.util.Log
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.rafee_m.dnshub.BuildConfig
import org.rafee_m.dnshub.IPrivilegedService
import org.rafee_m.dnshub.PrivilegedService
import rikka.shizuku.Shizuku

/**
 * [ShizukuGateway] with the real Shizuku. Its callbacks become suspend functions here, which clean up after themselves when they are
 * cancelled: https://kotlinlang.org/api/kotlinx.coroutines/kotlinx-coroutines-core/kotlinx.coroutines/suspend-cancellable-coroutine.html
 */
class AndroidShizukuGateway(private val context: Context) : ShizukuGateway {

    override fun isRunning(): Boolean = runCatching { Shizuku.pingBinder() }.getOrDefault(false)

    override suspend fun requestAccess(): Boolean {
        if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) return true
        // Refused before with "don't ask again": Shizuku wouldn't show its question any more.
        if (Shizuku.shouldShowRequestPermissionRationale()) return false
        return suspendCancellableCoroutine { waiting ->
            val listener = object : Shizuku.OnRequestPermissionResultListener {
                override fun onRequestPermissionResult(requestCode: Int, grantResult: Int) {
                    if (requestCode != ACCESS_REQUEST) return
                    Shizuku.removeRequestPermissionResultListener(this)
                    if (waiting.isActive) waiting.resume(grantResult == PackageManager.PERMISSION_GRANTED)
                }
            }
            waiting.invokeOnCancellation { Shizuku.removeRequestPermissionResultListener(listener) }
            Shizuku.addRequestPermissionResultListener(listener)
            try {
                Shizuku.requestPermission(ACCESS_REQUEST)
            } catch (error: RuntimeException) {
                // An exception thrown in here isn't a cancellation, so the listener has to go by hand.
                Shizuku.removeRequestPermissionResultListener(listener)
                throw error
            }
        }
    }

    /**
     * Shizuku starts [PrivilegedService] in a process of its own with the rights of the ADB shell; that runs `pm grant`. The call waits
     * for `pm` to end, about a second, so it must not run on the main thread, where Shizuku hands over the connection.
     */
    override suspend fun grantSecureSettings() {
        val helper = CompletableDeferred<IBinder>()
        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                if (binder != null) helper.complete(binder) else helper.completeExceptionally(IllegalStateException("no helper"))
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                helper.completeExceptionally(IllegalStateException("the helper ended"))
            }
        }
        val service = Shizuku.UserServiceArgs(ComponentName(context.packageName, PrivilegedService::class.java.name))
            .processNameSuffix("service")
            .debuggable(BuildConfig.DEBUG)
            .daemon(false)
            .version(BuildConfig.VERSION_CODE)
        try {
            Shizuku.bindUserService(service, connection)
            val binder = helper.await()
            withContext(Dispatchers.IO) { IPrivilegedService.Stub.asInterface(binder).grantWriteSecureSettings(context.packageName) }
        } catch (error: RuntimeException) {
            // Only here: the page says what the user can do, not what `pm` wrote. (A cancellation is a RuntimeException on the JVM.)
            if (error !is CancellationException) Log.w("ShizukuGateway", "granting failed", error)
            throw error
        } finally {
            // `true` also ends the helper's process (`PrivilegedService.destroy`).
            runCatching { Shizuku.unbindUserService(service, connection, true) }
        }
    }

    private companion object {
        const val ACCESS_REQUEST = 1
    }
}
