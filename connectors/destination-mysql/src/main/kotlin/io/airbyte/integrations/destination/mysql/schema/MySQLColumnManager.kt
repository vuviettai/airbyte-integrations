/*
 * Copyright (c) 2026 Airbyte, Inc., all rights reserved.
 */

package io.airbyte.integrations.destination.mysql.schema

import io.airbyte.cdk.load.component.ColumnType
import io.airbyte.cdk.load.schema.model.ColumnSchema
import io.airbyte.integrations.destination.mysql.spec.MySQLConfiguration
import io.airbyte.integrations.destination.mysql.sql.MySQLDataType
import jakarta.inject.Singleton

/**
 * Manages column names and ordering for MySQL tables based on whether legacy raw tables mode is
 * enabled. Column names honor `MySQLConfiguration.internalColumnPrefix` (see [MySQLMetaColumns]).
 */
@Singleton
class MySQLColumnManager(
    private val config: MySQLConfiguration,
) {
    private val meta get() = config.metaColumns

    /**
     * Get the list of column names for a table in the order they should appear in the CSV file
     * and LOAD DATA INFILE statement.
     *
     * @param columnSchema The schema containing column information (ignored in raw mode)
     * @return List of column names in the correct order
     */
    fun getTableColumnNames(columnSchema: ColumnSchema): List<String> {
        return buildList {
            addAll(getMetaColumnNames())
            addAll(columnSchema.finalSchema.keys)
        }
    }

    /**
     * Get the list of Airbyte meta column names. In schema mode, these are the standard meta
     * columns. In raw mode, they include loaded_at and data columns.
     *
     * @return Set of meta column names
     */
    fun getMetaColumnNames(): Set<String> =
        if (config.legacyRawTablesOnly) {
            // Deliberately excludes `meta.data`: callers use this set to filter OUT pure
            // infrastructure columns, and in raw mode `data` is the one real column schema-diffing
            // needs to see (it holds the actual payload), not something to hide.
            meta.rawModeColumnNames
        } else {
            meta.schemaModeColumnNames
        }

    /**
     * Get the Airbyte meta columns as a map of column name to ColumnType. This provides both the
     * column names and their types for table creation.
     *
     * @return Map of meta column names to their types
     */
    fun getMetaColumns(): LinkedHashMap<String, ColumnType> {
        return if (config.legacyRawTablesOnly) {
            linkedMapOf(
                meta.rawId to ColumnType(MySQLDataType.VARCHAR_1024.typeName, false),
                meta.extractedAt to ColumnType(MySQLDataType.TIMESTAMP.typeName, false),
                meta.meta to ColumnType(MySQLDataType.JSON.typeName, false),
                meta.generationId to ColumnType(MySQLDataType.BIGINT.typeName, false),
                meta.loadedAt to ColumnType(MySQLDataType.TIMESTAMP.typeName, true),
            )
        } else {
            linkedMapOf(
                meta.rawId to ColumnType(MySQLDataType.VARCHAR_1024.typeName, false),
                meta.extractedAt to ColumnType(MySQLDataType.TIMESTAMP.typeName, false),
                meta.meta to ColumnType(MySQLDataType.JSON.typeName, false),
                meta.generationId to ColumnType(MySQLDataType.BIGINT.typeName, false),
            )
        }
    }

    fun getGenerationIdColumnName(): String = meta.generationId
}
