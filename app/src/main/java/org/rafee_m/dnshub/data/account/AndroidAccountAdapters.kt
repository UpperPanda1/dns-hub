package org.rafee_m.dnshub.data.account

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import com.google.crypto.tink.Aead
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.aead.AeadConfig
import com.google.crypto.tink.aead.AesGcmKeyManager
import com.google.crypto.tink.integration.android.AndroidKeysetManager
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.ProviderException
import org.rafee_m.dnshub.data.TokenManager
import org.rafee_m.dnshub.data.nextdns.profile.nextDnsProfileIdFromHostname

/**
 * The Android side of the account store (CLAUDE.md §8 "Android at the edges"): SharedPreferences, Tink with the
 * Android Keystore, and ADNS's old single-account store. The logic lives in [AccountRepository], which only sees the
 * interfaces, so it is tested on the JVM.
 */
object AccountRepositories {
    @Volatile
    private var instance: AccountRepository? = null

    fun getInstance(context: Context): AccountRepository {
        val appContext = context.applicationContext
        return instance ?: synchronized(this) {
            instance ?: AccountRepository(
                storage = SharedPreferencesKeyValueStorage(
                    appContext.getSharedPreferences(AccountRepository.ACCOUNTS_FILE, Context.MODE_PRIVATE),
                ),
                cipher = TinkSecretCipher { KeystoreAead.get(appContext) },
                legacy = AndroidLegacyCredentialSource(
                    tokenManager = TokenManager.getInstance(appContext),
                    settings = appContext.getSharedPreferences("adns_settings", Context.MODE_PRIVATE),
                ),
            ).also { instance = it }
        }
    }
}

internal class SharedPreferencesKeyValueStorage(private val preferences: SharedPreferences) : KeyValueStorage {
    override fun read(key: String): String? = preferences.getString(key, null)

    /**
     * `commit()` (not `apply()`): it writes synchronously and reports whether the write reached the disk, so the
     * repository only updates its in-memory state after the data is safe. Callers are already on a background
     * thread. https://developer.android.com/reference/android/content/SharedPreferences.Editor#commit()
     *
     * Lint's `UseKtx` asks for the `edit { }` extension, but that returns `Unit` and drops `commit()`'s result,
     * which is the whole point here.
     */
    @SuppressLint("UseKtx")
    override fun write(changes: Map<String, String?>): Boolean {
        val editor = preferences.edit()
        changes.forEach { (key, value) -> if (value == null) editor.remove(key) else editor.putString(key, value) }
        return editor.commit()
    }
}

/**
 * The one Tink AEAD of the app, wrapped by a key in the Android Keystore (hardware-backed where the phone has it;
 * that key never leaves the device). Shared by [TokenManager] and the account store: two separate builders could
 * each create a keyset on first use, and data encrypted with the one that lost the race would be unreadable.
 * https://developers.google.com/tink/android-key-management
 */
internal object KeystoreAead {
    @Volatile
    private var aead: Aead? = null

    @Throws(GeneralSecurityException::class, IOException::class)
    fun get(context: Context): Aead = aead ?: synchronized(this) {
        aead ?: build(context.applicationContext).also { aead = it }
    }

    private fun build(context: Context): Aead {
        AeadConfig.register()
        return AndroidKeysetManager.Builder()
            .withSharedPref(context, "tink_keyset", TokenManager.TINK_PREFS_FILE)
            .withKeyTemplate(AesGcmKeyManager.aes256GcmTemplate())
            .withMasterKeyUri("android-keystore://secure_string_master_key")
            .build()
            .keysetHandle
            // The `Configuration` overload replaces the deprecated one-argument call (read in the Tink 1.22.0 jar).
            .getPrimitive(RegistryConfiguration.get(), Aead::class.java)
    }
}

/**
 * [SecretCipher] on Tink. Keystore problems surface as different exception types (a lost key, a busy secure chip:
 * `ProviderException`; a keyset file that can't be read: `IOException`); all become [GeneralSecurityException], the
 * one type the repository handles, so none of them can crash the app.
 */
internal class TinkSecretCipher(private val aead: () -> Aead) : SecretCipher {
    override fun encrypt(plain: ByteArray, associatedData: ByteArray): ByteArray =
        guarded { aead().encrypt(plain, associatedData) }

    override fun decrypt(cipher: ByteArray, associatedData: ByteArray): ByteArray =
        guarded { aead().decrypt(cipher, associatedData) }

    private inline fun guarded(block: () -> ByteArray): ByteArray = try {
        block()
    } catch (error: IOException) {
        throw GeneralSecurityException(error)
    } catch (error: ProviderException) {
        throw GeneralSecurityException(error)
    }
}

/** ADNS's single sign-in ([TokenManager]) plus the profile in the saved Private DNS hostname. */
internal class AndroidLegacyCredentialSource(
    private val tokenManager: TokenManager,
    private val settings: SharedPreferences,
) : LegacyCredentialSource {
    override fun read(): LegacyNextDnsCredential? {
        val key = tokenManager.getApiKey() ?: return null
        return LegacyNextDnsCredential(
            apiKey = key,
            email = tokenManager.getEmail(),
            profileId = nextDnsProfileIdFromHostname(settings.getString("enhanced_url", null)),
        )
    }

    override fun clear() {
        tokenManager.destroyApiKey()
        tokenManager.destroyEmail()
    }
}
