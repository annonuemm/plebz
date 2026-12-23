package com.edde746.plezy.importer

import java.security.KeyStore
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Plebz: the Android Keystore key Plebz 2.x wraps its keys with (its `VaultKeyChannel.kt`): AES-256-GCM, the wrapped
 * bytes being IV, ciphertext and tag. Keystore keys belong to the app that made them, so this opens only for an install
 * under 2.x's own application id. The key is only read here, never made.
 */
internal object AndroidPlebzKeystore : PlebzKeystore {
    private const val ALIAS = "plebz_vault_wrap_v1"
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128

    override suspend fun unwrap(wrapped: ByteArray): PlebzUnwrapped {
        if (wrapped.size <= IV_BYTES + TAG_BITS / 8) return PlebzUnwrapped.Lost
        return try {
            val key = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.getKey(ALIAS, null) as? SecretKey
                ?: return PlebzUnwrapped.Lost
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, wrapped, 0, IV_BYTES))
            PlebzUnwrapped.Key(cipher.doFinal(wrapped, IV_BYTES, wrapped.size - IV_BYTES))
        } catch (_: AEADBadTagException) {
            PlebzUnwrapped.Lost
        } catch (e: Exception) {
            // Whatever else the Keystore reports can pass: only a missing key and a wrong tag are for good.
            PlebzUnwrapped.Later(e)
        }
    }
}
