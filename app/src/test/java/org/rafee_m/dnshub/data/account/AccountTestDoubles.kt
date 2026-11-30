package org.rafee_m.dnshub.data.account

import java.security.GeneralSecurityException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import org.rafee_m.dnshub.data.nextdns.auth.NextDnsManagementSession
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService

/** In-memory SharedPreferences stand-in. [failWrites] makes every write fail, like a full disk. */
internal class FakeStorage : KeyValueStorage {
    val values = mutableMapOf<String, String>()
    var failWrites = false

    override fun read(key: String): String? = values[key]

    override fun write(changes: Map<String, String?>): Boolean {
        if (failWrites) return false
        changes.forEach { (key, value) -> if (value == null) values.remove(key) else values[key] = value }
        return true
    }
}

/**
 * Not real encryption: XOR plus the associated data written in front, so a test can prove that (1) the stored bytes
 * don't contain the plain text and (2) an entry moved under another account id no longer decrypts, which is what
 * Tink's AEAD guarantees for real.
 */
internal class FakeCipher : SecretCipher {
    var failAll = false

    override fun encrypt(plain: ByteArray, associatedData: ByteArray): ByteArray {
        if (failAll) throw GeneralSecurityException("fake failure")
        return byteArrayOf(associatedData.size.toByte()) + associatedData + plain.map { (it.toInt() xor 0x5A).toByte() }
    }

    override fun decrypt(cipher: ByteArray, associatedData: ByteArray): ByteArray {
        if (failAll) throw GeneralSecurityException("fake failure")
        val size = cipher.firstOrNull()?.toInt() ?: throw GeneralSecurityException("empty")
        val stored = cipher.copyOfRange(1, 1 + size)
        if (!stored.contentEquals(associatedData)) throw GeneralSecurityException("wrong associated data")
        return cipher.copyOfRange(1 + size, cipher.size).map { (it.toInt() xor 0x5A).toByte() }.toByteArray()
    }
}

internal class FakeLegacy(var stored: LegacyNextDnsCredential?) : LegacyCredentialSource {
    var cleared = 0

    override fun read(): LegacyNextDnsCredential? = stored

    override fun clear() {
        stored = null
        cleared++
    }
}

/** Sequential ids (`id-1`, `id-2`, …) so assertions can name them. */
internal fun sequentialIds(): () -> String {
    var next = 0
    return { "id-${++next}" }
}

internal fun nextDnsKey(key: String) = AccountCredential.NextDnsApiKey(key)

internal fun storedNextDns(
    id: String,
    email: String? = "$id@example.com",
    key: String? = "key-$id",
) = StoredAccount(
    id = AccountId(id),
    service = DnsService.NEXTDNS,
    email = email,
    profileId = null,
    profileName = null,
    adGuardAccountId = null,
    credential = key?.let(::nextDnsKey),
)

internal fun repository(
    storage: FakeStorage = FakeStorage(),
    cipher: FakeCipher = FakeCipher(),
    legacy: LegacyCredentialSource? = null,
    newId: () -> String = sequentialIds(),
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) = AccountRepository(
    storage = storage,
    cipher = cipher,
    legacy = legacy,
    newId = newId,
    ioDispatcher = ioDispatcher,
)

internal val AccountRepository.session: NextDnsManagementSession get() = nextDnsSession.value
