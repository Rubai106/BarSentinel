package com.barsentinel.data.evidence

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/**
 * Android Keystore holder for the vault key (completion build, item 8).
 *
 * Thin wrapper only: it creates (once) and returns the AES key used by
 * [com.barsentinel.domain.evidence.VaultEncryption]. The key material
 * never leaves the Keystore — this object only ever hands out a
 * [SecretKey] reference, and the key is unusable if the app is
 * uninstalled or the device is wiped.
 *
 * NOT unit-testable: every call here needs the Android runtime
 * (`AndroidKeyStore` provider). It is exercised on-device only, after
 * the app's normal build. The crypto itself is tested in pure JVM
 * tests against [com.barsentinel.domain.evidence.VaultEncryptionTest].
 *
 * Deliberately NOT `setUserAuthenticationRequired(true)`: the vault is
 * opened from inside the app (which is itself behind the device lock
 * and the SOS device-auth gate), and a per-read biometric prompt would
 * change the vault screens' behaviour. The key is still bound to this
 * device and this app — it cannot be extracted or used elsewhere.
 */
object VaultKeyProvider {

    private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    private const val KEY_ALIAS = "barsentinel_vault_key"

    /** Returns the existing vault key, generating it on first use. */
    fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        val existing = keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry
        if (existing != null) return existing.secretKey

        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true)
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
            .apply { init(spec) }
            .generateKey()
    }
}
