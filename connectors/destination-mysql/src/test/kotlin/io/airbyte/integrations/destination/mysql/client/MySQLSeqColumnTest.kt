/*
 * Copyright (c) 2026 Airbyte, Inc., all rights reserved.
 */

package io.airbyte.integrations.destination.mysql.client

import io.airbyte.cdk.load.command.DestinationStream
import io.airbyte.cdk.load.component.ColumnType
import io.airbyte.cdk.load.schema.model.TableName
import io.airbyte.integrations.destination.mysql.schema.MySQLColumnManager
import io.airbyte.integrations.destination.mysql.schema.MySQLMetaColumns
import io.airbyte.integrations.destination.mysql.spec.MySQLConfiguration
import io.airbyte.integrations.destination.mysql.sql.MySQLDirectLoadSqlGenerator
import io.mockk.every
import io.mockk.mockk
import java.sql.Connection
import java.sql.ResultSet
import java.sql.Statement
import javax.sql.DataSource
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class MySQLSeqColumnTest {
    private val config =
        mockk<MySQLConfiguration> {
            every { metaColumns } returns MySQLMetaColumns("_internal")
            every { legacyRawTablesOnly } returns false
        }
    private val columnManager = MySQLColumnManager(config)
    private val generator = MySQLDirectLoadSqlGenerator(columnManager, config)
    private val table = TableName("datagate", "data_gw_stg_bmte_skss_c12_khamthai")

    private val stream =
        mockk<DestinationStream>(relaxed = true) {
            every { tableSchema.columnSchema.finalSchema } returns mapOf("id" to ColumnType("text", true))
            every { tableSchema.getPrimaryKey() } returns emptyList()
            every { tableSchema.getCursor() } returns emptyList()
        }

    @Test
    fun `new table gets an auto-increment seq primary key`() {
        val (create, _) = generator.createTable(stream, table, replace = false)
        assertTrue(create.contains("`_internal_seq` BIGINT NOT NULL AUTO_INCREMENT"), create)
        assertTrue(create.contains("PRIMARY KEY (`_internal_seq`)"), create)
        assertFalse(create.contains("AUTO_INCREMENT ="), create)
    }

    @Test
    fun `rebuilt table continues the old sequence`() {
        val (create, _) = generator.createTable(stream, table, replace = true, seqStart = 5_818_618)
        assertTrue(create.trimEnd().endsWith(") AUTO_INCREMENT = 5818618;"), create)
    }

    @Test
    fun `seq is not a write column`() {
        assertFalse("_internal_seq" in columnManager.getMetaColumnNames())
        val loadData = generator.loadDataInfile(table, "/tmp/x.csv", listOf("_internal_raw_id", "id"))
        assertFalse(loadData.contains("_internal_seq"), loadData)
    }

    @Test
    fun `seq is invisible to schema diffing and to the LOAD DATA column list`() {
        val client = MySQLAirbyteClient(dataSourceReturning(listOf("_internal_raw_id", "_internal_extracted_at", "_internal_meta", "_internal_generation_id", "_internal_seq", "id")), generator, columnManager, config)

        assertEquals(mapOf("id" to ColumnType("text", true)), client.getColumnsFromDb(table))
        assertEquals(listOf("_internal_raw_id", "_internal_extracted_at", "_internal_meta", "_internal_generation_id", "id"), client.describeTable(table))
        // nothing to drop: the stream has exactly the user column id
        val (_, deleted, _) = client.generateSchemaChanges(client.getColumnsFromDb(table), mapOf("id" to ColumnType("text", true)))
        assertTrue(deleted.isEmpty(), deleted.toString())
    }

    /** A DataSource whose every query returns information_schema.columns rows for [columns]. */
    private fun dataSourceReturning(columns: List<String>): DataSource {
        fun resultSet(): ResultSet {
            var i = -1
            return mockk(relaxed = true) {
                every { next() } answers { ++i < columns.size }
                every { getString("column_name") } answers { columns[i] }
                every { getString("data_type") } answers { if (columns[i] == "_internal_seq") "bigint" else "text" }
                every { getString("is_nullable") } answers { if (columns[i] == "_internal_seq") "NO" else "YES" }
            }
        }
        val statement = mockk<Statement>(relaxed = true) { every { executeQuery(any()) } answers { resultSet() } }
        val conn = mockk<Connection>(relaxed = true) { every { createStatement() } returns statement }
        return mockk<DataSource> { every { connection } returns conn }
    }
}
