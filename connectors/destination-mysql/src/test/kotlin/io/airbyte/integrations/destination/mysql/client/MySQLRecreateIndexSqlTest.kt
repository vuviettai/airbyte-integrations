/*
 * Copyright (c) 2026 Airbyte, Inc., all rights reserved.
 */

package io.airbyte.integrations.destination.mysql.client

import io.airbyte.cdk.load.component.ColumnType
import io.airbyte.cdk.load.schema.model.TableName
import io.airbyte.integrations.destination.mysql.sql.MySQLDirectLoadSqlGenerator
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class MySQLRecreateIndexSqlTest {
    private val generator = MySQLDirectLoadSqlGenerator(mockk(relaxed = true), mockk(relaxed = true))
    private val table = TableName("datagate", "data_gw_stg_pb_doituong")
    private val schema = mapOf("idbanghi" to ColumnType("text", true), "phienban" to ColumnType("bigint", true), "_query_end_time" to ColumnType("text", true))

    private fun sql(pkExists: Boolean, cursorExists: Boolean) =
        generator.matchSchemas(
            tableName = table,
            columnsToAdd = emptyMap(),
            columnsToRemove = emptyMap(),
            columnsToModify = emptyMap(),
            recreatePrimaryKeyIndex = true,
            primaryKeyColumnNames = listOf("idbanghi", "phienban"),
            finalSchema = schema,
            recreateCursorIndex = true,
            cursorColumnName = "_query_end_time",
            primaryKeyIndexExists = pkExists,
            cursorIndexExists = cursorExists,
        )

    @Test
    fun `table without indexes (after Clear data) only creates them`() {
        val s = sql(pkExists = false, cursorExists = false)
        assertFalse(s.contains("DROP INDEX"), s)
        assertTrue(s.contains("CREATE INDEX `idx_pk` ON `datagate`.`data_gw_stg_pb_doituong` (`idbanghi`(50), `phienban`)"), s)
        assertTrue(s.contains("CREATE INDEX `idx_cursor`"), s)
    }

    @Test
    fun `existing indexes are dropped before being recreated`() {
        val s = sql(pkExists = true, cursorExists = true)
        assertTrue(s.contains("DROP INDEX `idx_pk`"), s)
        assertTrue(s.contains("DROP INDEX `idx_cursor`"), s)
    }
}
