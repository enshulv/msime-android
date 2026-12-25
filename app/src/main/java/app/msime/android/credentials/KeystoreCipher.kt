/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.credentials

import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyInfo
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory

class KeystoreCipher : AesGcmCipher() {
    override fun sealingKey(): SecretKey = existingKey() ?: createKey()

    override fun openingKey(): SecretKey = existingKey() ?: throw GeneralSecurityException("no credential key")

    override fun isPermanentlyUnusable(failure: Exception): Boolean =
        failure is KeyPermanentlyInvalidatedException || reportsCorruption(failure) || cannotEncrypt()

    override fun discardKey() = keyStore().deleteEntry(ALIAS)

    private fun reportsCorruption(failure: Exception): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            generateSequence<Throwable>(failure) { it.cause }.any {
                it is android.security.KeyStoreException &&
                    it.numericErrorCode == android.security.KeyStoreException.ERROR_KEY_CORRUPTED
            }

    private fun cannotEncrypt(): Boolean = try {
        existingKey()?.let { key ->
            val info = SecretKeyFactory.getInstance(key.algorithm, PROVIDER).getKeySpec(key, KeyInfo::class.java)
            (info as KeyInfo).purposes and KeyProperties.PURPOSE_ENCRYPT == 0
        } ?: false
    } catch (e: Exception) {
        false
    }

    private fun existingKey(): SecretKey? = keyStore().getKey(ALIAS, null) as SecretKey?

    private fun keyStore(): KeyStore = KeyStore.getInstance(PROVIDER).apply { load(null) }

    private fun createKey(): SecretKey {
        val purposes = KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        val spec = KeyGenParameterSpec.Builder(ALIAS, purposes)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER)
        generator.init(spec)
        return generator.generateKey()
    }

    private companion object {
        const val PROVIDER = "AndroidKeyStore"
        const val ALIAS = "msime_credentials"
    }
}
