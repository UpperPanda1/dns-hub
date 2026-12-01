package org.rafee_m.dnshub.data.account

import java.security.GeneralSecurityException

/**
 * The few things the account repository needs from SharedPreferences, behind an interface so JVM tests can pass an
 * in-memory map instead of an Android `Context` (CLAUDE.md §8 "Android at the edges").
 */
interface KeyValueStorage {
    fun read(key: String): String?

    /**
     * Writes every change in **one** atomic commit (a `null` value removes the key). Returns false if the write
     * didn't reach the disk; then nothing of it is applied.
     */
    fun write(changes: Map<String, String?>): Boolean
}

/**
 * Authenticated encryption ("AEAD": the ciphertext can't be read **or changed** without the key). The
 * [associatedData] is not secret but is checked on decryption: DNS Hub passes the account id, so an entry copied
 * under another account's name fails to decrypt instead of becoming that account.
 * https://developers.google.com/tink/aead
 */
interface SecretCipher {
    @Throws(GeneralSecurityException::class)
    fun encrypt(plain: ByteArray, associatedData: ByteArray): ByteArray

    @Throws(GeneralSecurityException::class)
    fun decrypt(cipher: ByteArray, associatedData: ByteArray): ByteArray
}
