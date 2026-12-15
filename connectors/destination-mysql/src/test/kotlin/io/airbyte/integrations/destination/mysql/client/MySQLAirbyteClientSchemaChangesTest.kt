/*
 * Copyright (c) 2026 Airbyte, Inc., all rights reserved.
 */

package io.airbyte.integrations.destination.mysql.client

import io.airbyte.cdk.load.component.ColumnType
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class MySQLAirbyteClientSchemaChangesTest {
    private val client = MySQLAirbyteClient(mockk(), mockk(), mockk(), mockk())

    @Test
    fun `manually narrowed string column is not converted back to text`() {
        // information_schema reports a hand-made varchar(64) as "varchar" -> normalized "varchar(1024)"
        val (_, _, modified) =
            client.generateSchemaChanges(
                columnsInDb = mapOf("idbanghi" to ColumnType("varchar(1024)", true), "hovaten" to ColumnType("char", true)),
                columnsInStream = mapOf("idbanghi" to ColumnType("text", true), "hovaten" to ColumnType("text", true)),
            )
        assertTrue(modified.isEmpty(), "unexpected changes: $modified")
    }

    @Test
    fun `real type changes are still applied`() {
        val (_, _, modified) =
            client.generateSchemaChanges(
                columnsInDb =
                    mapOf(
                        "phienban" to ColumnType("text", true),
                        "ts" to ColumnType("text", true),
                        "n" to ColumnType("varchar(1024)", true),
                    ),
                columnsInStream =
                    mapOf(
                        "phienban" to ColumnType("bigint", true),
                        "ts" to ColumnType("varchar(1024)", true),
                        "n" to ColumnType("bigint", true),
                    ),
            )
        assertEquals(setOf("phienban", "ts", "n"), modified.keys)
    }
}
