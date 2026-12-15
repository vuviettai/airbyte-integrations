/*
 * Copyright (c) 2026 Airbyte, Inc., all rights reserved.
 */

package io.airbyte.integrations.destination.postgres.crypto

import java.util.Base64
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

internal class AesGcmCipherTest {

    private val validKey = Base64.getEncoder().encodeToString(ByteArray(32) { it.toByte() })

    @Test
    fun `round trips plaintext through encrypt and decrypt`() {
        val cipher = AesGcmCipher(validKey)
        val plaintext = "some-sensitive-value"

        val ciphertext = cipher.encrypt(plaintext)

        assertNotEquals(plaintext, ciphertext)
        assertEquals(plaintext, cipher.decrypt(ciphertext))
    }

    @Test
    fun `same plaintext encrypts to different ciphertext each time`() {
        val cipher = AesGcmCipher(validKey)

        val first = cipher.encrypt("value")
        val second = cipher.encrypt("value")

        assertNotEquals(first, second)
    }

    @Test
    fun `rejects a key that is not valid base64`() {
        assertThrows(IllegalArgumentException::class.java) { AesGcmCipher("not-valid-base64!!!") }
    }

    @Test
    fun `rejects a key that does not decode to 32 bytes`() {
        val shortKey = Base64.getEncoder().encodeToString(ByteArray(16))
        assertThrows(IllegalArgumentException::class.java) { AesGcmCipher(shortKey) }
    }
}
