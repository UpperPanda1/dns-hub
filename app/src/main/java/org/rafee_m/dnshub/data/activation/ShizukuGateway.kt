package org.rafee_m.dnshub.data.activation

/**
 * What the app needs from Shizuku, a free app that lends other apps the rights of the ADB shell. Behind an interface, so the order of the
 * steps can be tested without Android (`shizukuActivation`).
 * https://github.com/RikkaApps/Shizuku-API
 */
interface ShizukuGateway {

    fun isRunning(): Boolean

    /** Asks the user to let this app use Shizuku, unless they already have. False when they refuse. Throws when Shizuku is gone. */
    suspend fun requestAccess(): Boolean

    /** Gives this app `WRITE_SECURE_SETTINGS`. Throws when that fails; whether it worked is for Android to say, not for this. */
    suspend fun grantSecureSettings()
}
