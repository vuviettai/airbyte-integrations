/*
 * Copyright (c) 2026 Airbyte, Inc., all rights reserved.
 */

package io.airbyte.integrations.destination.postgres.crypto

import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * AES-256-GCM encryption for column-level "at-rest" encryption (see
 * [io.airbyte.integrations.destination.postgres.write.transform.PostgresColumnEncryptor]).
 *
 * Output format: `base64(nonce[12 bytes] || ciphertext || tag[16 bytes])`. A random nonce is
 * generated for every call to [encrypt], so two encryptions of the same plaintext never produce
 * the same ciphertext - this maximizes confidentiality (no equality information about the
 * plaintext leaks from the stored ciphertext) at the cost of equality/dedupe/join semantics on
 * the encrypted column downstream. This connector never decrypts data itself (it only writes);
 * [decrypt] exists for use by unit tests and as a reference implementation for downstream
 * consumers.
 */
class AesGcmCipher(base64Key: String) {
    private val keySpec: SecretKeySpec

    init {
        val keyBytes =
            try {
                Base64.getDecoder().decode(base64Key)
            } catch (e: IllegalArgumentException) {
                throw IllegalArgumentException("Encryption key must be valid base64.", e)
            }
        require(keyBytes.size == KEY_SIZE_BYTES) {
            "Encryption key must decode to exactly $KEY_SIZE_BYTES bytes (a 256-bit AES key); got ${keyBytes.size} bytes."
        }
        keySpec = SecretKeySpec(keyBytes, "AES")
    }

    fun encrypt(plaintext: String): String {
        val nonce = ByteArray(NONCE_SIZE_BYTES).also { secureRandom.nextBytes(it) }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, keySpec, GCMParameterSpec(TAG_SIZE_BITS, nonce))
        val ciphertext = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        return Base64.getEncoder().encodeToString(nonce + ciphertext)
    }

    /** Reference implementation for downstream consumers; not called by the write path. */
    fun decrypt(encoded: String): String {
        val bytes = Base64.getDecoder().decode(encoded)
        require(bytes.size > NONCE_SIZE_BYTES) { "Ciphertext too short to contain a nonce." }
        val nonce = bytes.copyOfRange(0, NONCE_SIZE_BYTES)
        val ciphertext = bytes.copyOfRange(NONCE_SIZE_BYTES, bytes.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, keySpec, GCMParameterSpec(TAG_SIZE_BITS, nonce))
        return String(cipher.doFinal(ciphertext), Charsets.UTF_8)
    }

    companion object {
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val KEY_SIZE_BYTES = 32
        private const val NONCE_SIZE_BYTES = 12
        private const val TAG_SIZE_BITS = 128
        private val secureRandom = SecureRandom()
    }
}
