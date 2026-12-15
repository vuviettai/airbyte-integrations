/*
 * Copyright (c) 2026 Airbyte, Inc., all rights reserved.
 */

package io.airbyte.integrations.destination.postgres.write.transform

import io.airbyte.cdk.load.data.NullValue
import io.airbyte.cdk.load.data.StringValue
import io.airbyte.integrations.destination.postgres.crypto.AesGcmCipher
import java.util.Base64
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test

internal class PostgresColumnEncryptorTest {

    private val cipher =
        AesGcmCipher(Base64.getEncoder().encodeToString(ByteArray(32) { it.toByte() }))

    @Test
    fun `encrypts only the configured columns`() {
        val encryptor = PostgresColumnEncryptor(cipher, setOf("ssn"))
        val record =
            mapOf(
                "ssn" to StringValue("123-45-6789"),
                "name" to StringValue("Jane Doe"),
            )

        val result = encryptor.encrypt(record)

        assertNotEquals(record["ssn"], result["ssn"])
        assertEquals(StringValue("Jane Doe"), result["name"])
        assertEquals("123-45-6789", cipher.decrypt((result["ssn"] as StringValue).value))
    }

    @Test
    fun `leaves a null value as null instead of encrypting it`() {
        val encryptor = PostgresColumnEncryptor(cipher, setOf("ssn"))
        val record = mapOf("ssn" to NullValue)

        val result = encryptor.encrypt(record)

        assertEquals(NullValue, result["ssn"])
    }

    @Test
    fun `returns the same record instance when there are no columns to encrypt`() {
        val encryptor = PostgresColumnEncryptor(cipher, emptySet())
        val record = mapOf("ssn" to StringValue("123-45-6789"))

        val result = encryptor.encrypt(record)

        assertSame(record, result)
    }
}
