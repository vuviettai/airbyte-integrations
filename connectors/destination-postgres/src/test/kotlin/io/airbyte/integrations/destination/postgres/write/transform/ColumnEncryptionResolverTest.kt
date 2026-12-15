/*
 * Copyright (c) 2026 Airbyte, Inc., all rights reserved.
 */

package io.airbyte.integrations.destination.postgres.write.transform

import io.airbyte.integrations.destination.postgres.spec.ColumnEncryptionDisabled
import io.airbyte.integrations.destination.postgres.spec.ColumnEncryptionEnabled
import io.airbyte.integrations.destination.postgres.spec.EncryptedColumnRef
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

internal class ColumnEncryptionResolverTest {

    @Test
    fun `disabled config resolves no columns`() {
        val resolved = ColumnEncryptionDisabled().resolveEncryptedColumns("ns", "stream")
        assertEquals(emptySet<String>(), resolved)
    }

    @Test
    fun `matches by stream name when namespace is unset on the rule`() {
        val config =
            ColumnEncryptionEnabled(
                encryptionKey = "key",
                encryptedColumns = listOf(EncryptedColumnRef(stream = "users", column = "ssn")),
            )

        assertEquals(setOf("ssn"), config.resolveEncryptedColumns("any_ns", "users"))
        assertEquals(setOf("ssn"), config.resolveEncryptedColumns(null, "users"))
        assertEquals(emptySet<String>(), config.resolveEncryptedColumns("any_ns", "other_stream"))
    }

    @Test
    fun `matches only the exact namespace when the rule specifies one`() {
        val config =
            ColumnEncryptionEnabled(
                encryptionKey = "key",
                encryptedColumns =
                    listOf(EncryptedColumnRef(namespace = "prod", stream = "users", column = "ssn")),
            )

        assertEquals(setOf("ssn"), config.resolveEncryptedColumns("prod", "users"))
        assertEquals(emptySet<String>(), config.resolveEncryptedColumns("staging", "users"))
        assertEquals(emptySet<String>(), config.resolveEncryptedColumns(null, "users"))
    }

    @Test
    fun `aggregates columns across multiple matching rules`() {
        val config =
            ColumnEncryptionEnabled(
                encryptionKey = "key",
                encryptedColumns =
                    listOf(
                        EncryptedColumnRef(stream = "users", column = "ssn"),
                        EncryptedColumnRef(stream = "users", column = "email"),
                        EncryptedColumnRef(stream = "orders", column = "card_number"),
                    ),
            )

        assertEquals(setOf("ssn", "email"), config.resolveEncryptedColumns("ns", "users"))
    }
}
