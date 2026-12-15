/*
 * Copyright (c) 2026 Airbyte, Inc., all rights reserved.
 */

package io.airbyte.integrations.destination.mysql.sql

import io.airbyte.cdk.load.command.Dedupe
import io.airbyte.cdk.load.command.DestinationStream
import io.airbyte.cdk.load.component.ColumnType
import io.airbyte.cdk.load.component.ColumnTypeChange
import io.airbyte.cdk.load.schema.model.TableName
import io.airbyte.cdk.load.table.CDC_DELETED_AT_COLUMN
import io.airbyte.integrations.destination.mysql.schema.MySQLColumnManager
import io.airbyte.integrations.destination.mysql.spec.MySQLConfiguration
import jakarta.inject.Singleton

internal const val COUNT_TOTAL_ALIAS = "total"

// MySQL index names only need to be unique WITHIN a table (unlike Postgres, where they're unique
// per-schema), so unlike the Postgres generator we don't need to embed the table name (and risk
// truncation) in these.
private const val PRIMARY_KEY_INDEX_NAME = "idx_pk"
private const val CURSOR_INDEX_NAME = "idx_cursor"
private const val EXTRACTED_AT_INDEX_NAME = "idx_extracted_at"

// MySQL cannot index a full TEXT/unbounded VARCHAR column - it requires an explicit key prefix
// length. This matches the old typing-deduping MySQL connector's choice of prefix length.
private const val INDEXED_TEXT_PREFIX_LENGTH = 50

@Singleton
class MySQLDirectLoadSqlGenerator(
    private val columnManager: MySQLColumnManager,
    private val mysqlConfiguration: MySQLConfiguration,
) {

    // Honors the user-configurable meta-column prefix (see MySQLMetaColumns); must be an instance
    // property (not a companion constant) since it depends on injected config.
    private val EXTRACTED_AT_COLUMN_NAME = quoteIdentifier(mysqlConfiguration.metaColumns.extractedAt)
    private val SEQ_COLUMN_NAME = quoteIdentifier(mysqlConfiguration.metaColumns.seq)

    companion object {
        private const val DEDUPED_TABLE_ALIAS = "deduped_source"
        private val DELETED_AT_COLUMN_NAME = quoteIdentifier(CDC_DELETED_AT_COLUMN)

        private fun quoteIdentifier(identifier: String) = "`${identifier.replace("`", "``")}`"
    }

    /**
     * Returns a pair of (createTableSql, createIndexesSql). Unlike Postgres, these are NOT wrapped
     * in a transaction: MySQL DDL statements each auto-commit individually regardless of any
     * surrounding BEGIN/COMMIT, so wrapping them would be misleading. A failure partway through
     * createIndexesSql can leave some indexes created and others not; callers should treat that as
     * a fatal, non-retriable-without-cleanup error.
     */
    /**
     * @param seqStart first `_seq` value of the new table (`AUTO_INCREMENT = n`), or null to start
     * at 1. When a refresh/overwrite rebuilds a table, the caller passes the old table's `MAX(seq)+1`
     * so the sequence keeps growing across the rebuild. A reader's saved `seq` cursor then never
     * points past the rows of the new table.
     */
    fun createTable(stream: DestinationStream, tableName: TableName, replace: Boolean, seqStart: Long? = null): Pair<String, String> {
        val metaColumns = columnManager.getMetaColumns()
        val userColumns = getUserColumns(stream)

        val columnDeclarations =
            buildList {
                    metaColumns.forEach { (columnName, columnType) ->
                        val nullability = if (columnType.nullable) "" else " NOT NULL"
                        add("${quoteIdentifier(columnName)} ${columnType.type}$nullability")
                    }
                    add("$SEQ_COLUMN_NAME BIGINT NOT NULL AUTO_INCREMENT")
                    userColumns.forEach { (columnName, columnType) ->
                        val nullability = if (columnType.nullable) "" else " NOT NULL"
                        add("${quoteIdentifier(columnName)} ${columnType.type}$nullability")
                    }
                    add("PRIMARY KEY ($SEQ_COLUMN_NAME)")
                }
                .joinToString(",\n")

        val tableOptions = seqStart?.takeIf { it > 1 }?.let { " AUTO_INCREMENT = $it" } ?: ""
        val dropTableIfExistsStatement =
            if (replace) "DROP TABLE IF EXISTS ${getFullyQualifiedName(tableName)};" else ""
        val createTableSql =
            """
            $dropTableIfExistsStatement
            CREATE TABLE IF NOT EXISTS ${getFullyQualifiedName(tableName)} (
                $columnDeclarations
            )$tableOptions;
            """
        val createIndexesSql = createIndexes(stream, tableName)
        return Pair(createTableSql, createIndexesSql)
    }

    private fun getUserColumns(stream: DestinationStream): Map<String, ColumnType> {
        return stream.tableSchema.columnSchema.finalSchema
    }

    private fun createIndexes(stream: DestinationStream, tableName: TableName): String {
        val finalSchema = stream.tableSchema.columnSchema.finalSchema

        // In raw tables mode, finalSchema is collapsed to just {_airbyte_data: JSON} (see
        // MySQLTableSchemaMapper.toFinalSchema) - the stream's actual PK/cursor columns don't exist
        // as real table columns, so we must not attempt to index them.
        val primaryKeyIndexStatement =
            if (mysqlConfiguration.legacyRawTablesOnly) ""
            else createPrimaryKeyIndexStatement(getPrimaryKeysColumnNames(stream), finalSchema, tableName)
        val cursorIndexStatement =
            if (mysqlConfiguration.legacyRawTablesOnly) ""
            else createCursorIndexStatement(getCursorColumnName(stream), finalSchema, tableName)
        val extractedAtIndexStatement =
            "CREATE INDEX ${quoteIdentifier(EXTRACTED_AT_INDEX_NAME)} ON ${getFullyQualifiedName(tableName)} ($EXTRACTED_AT_COLUMN_NAME);"

        return """
            $primaryKeyIndexStatement
            $cursorIndexStatement
            $extractedAtIndexStatement
        """
    }

    internal fun getPrimaryKeysColumnNames(stream: DestinationStream): List<String> {
        return stream.tableSchema.getPrimaryKey().flatten()
    }

    internal fun getCursorColumnName(stream: DestinationStream): String? {
        return stream.tableSchema.getCursor().firstOrNull()
    }

    /**
     * Builds a `col` or `col`(50) index-column expression, applying a key-prefix-length for
     * unbounded text columns (MySQL cannot index a full TEXT/unbounded VARCHAR column without one).
     * JSON columns cannot be indexed at all in MySQL (not even with a prefix) - `null` is returned
     * for those, and the caller skips the whole index rather than emit invalid DDL. This only
     * affects correctness of dedupe/upsert lookup *performance*, not correctness: upsert matching
     * uses plain `=` comparisons (supported natively on JSON in MySQL 8.0.3+), which work whether or
     * not an index backs them.
     */
    private fun indexColumnExpression(columnName: String, finalSchema: Map<String, ColumnType>): String? {
        val columnType = finalSchema[columnName]?.type ?: return quoteIdentifier(columnName)
        return when (columnType) {
            MySQLDataType.JSON.typeName -> null
            MySQLDataType.TEXT.typeName,
            MySQLDataType.VARCHAR_1024.typeName ->
                "${quoteIdentifier(columnName)}($INDEXED_TEXT_PREFIX_LENGTH)"
            else -> quoteIdentifier(columnName)
        }
    }

    private fun createPrimaryKeyIndexStatement(
        primaryKeyColumnNames: List<String>,
        finalSchema: Map<String, ColumnType>,
        tableName: TableName,
    ): String {
        if (primaryKeyColumnNames.isEmpty()) return ""
        val columnExpressions = primaryKeyColumnNames.mapNotNull { indexColumnExpression(it, finalSchema) }
        if (columnExpressions.isEmpty()) return ""
        return "CREATE INDEX ${quoteIdentifier(PRIMARY_KEY_INDEX_NAME)} ON ${getFullyQualifiedName(tableName)} (${columnExpressions.joinToString(", ")});"
    }

    private fun createCursorIndexStatement(
        cursorColumnName: String?,
        finalSchema: Map<String, ColumnType>,
        tableName: TableName,
    ): String {
        cursorColumnName ?: return ""
        val columnExpression = indexColumnExpression(cursorColumnName, finalSchema) ?: return ""
        return "CREATE INDEX ${quoteIdentifier(CURSOR_INDEX_NAME)} ON ${getFullyQualifiedName(tableName)} ($columnExpression);"
    }

    internal fun recreatePrimaryKeyIndex(
        primaryKeyColumnNames: List<String>,
        finalSchema: Map<String, ColumnType>,
        tableName: TableName,
        indexExists: Boolean = true,
    ): String {
        return """
            ${if (indexExists) dropIndex(PRIMARY_KEY_INDEX_NAME, tableName) else ""}
            ${createPrimaryKeyIndexStatement(primaryKeyColumnNames, finalSchema, tableName)}
        """
    }

    internal fun recreateCursorIndex(
        cursorColumnName: String?,
        finalSchema: Map<String, ColumnType>,
        tableName: TableName,
        indexExists: Boolean = true,
    ): String {
        return """
            ${if (indexExists) dropIndex(CURSOR_INDEX_NAME, tableName) else ""}
            ${createCursorIndexStatement(cursorColumnName, finalSchema, tableName)}
        """
    }

    private fun dropIndex(indexName: String, tableName: TableName): String =
        // MySQL has no "DROP INDEX IF EXISTS", so callers must only emit this when the index exists
        // (a table recreated by a Clear data/overwrite job has no idx_pk/idx_cursor yet).
        "ALTER TABLE ${getFullyQualifiedName(tableName)} DROP INDEX ${quoteIdentifier(indexName)};"

    /**
     * MySQL's RENAME TABLE is atomic (including across databases), so unlike Postgres this needs
     * no surrounding transaction.
     */
    fun overwriteTable(sourceTableName: TableName, targetTableName: TableName): String {
        return """
            DROP TABLE IF EXISTS ${getFullyQualifiedName(targetTableName)};
            RENAME TABLE ${getFullyQualifiedName(sourceTableName)} TO ${getFullyQualifiedName(targetTableName)};
            """
    }

    fun copyTable(columnNames: List<String>, sourceTableName: TableName, targetTableName: TableName): String {
        val quotedColumnNames = columnNames.joinToString(",") { quoteIdentifier(it) }
        return """
            INSERT INTO ${getFullyQualifiedName(targetTableName)} ($quotedColumnNames)
            SELECT $quotedColumnNames
            FROM ${getFullyQualifiedName(sourceTableName)};
            """
    }

    /**
     * Generates a multi-statement SQL script that upserts (merge) data from a source staging table
     * into a target table.
     *
     * Unlike Postgres, MySQL does not support data-modifying CTEs (a `WITH x AS (DELETE ...) ...`
     * is not legal MySQL), so this cannot be expressed as a single statement. Instead:
     * 1. The deduplicated source rows are materialized once into a session-scoped MySQL TEMPORARY
     * TABLE (avoiding recomputing the ROW_NUMBER() dedup three times).
     * 2. A JOIN-based `DELETE` removes hard-deleted rows from the target (if CDC hard delete is
     * enabled).
     * 3. A JOIN-based `UPDATE` updates existing rows in the target with newer source data.
     * 4. A plain `INSERT ... SELECT ... WHERE NOT EXISTS (...)` adds new rows.
     * 5. The temporary table is dropped.
     *
     * All 5 statements are returned as a single semicolon-separated string, intended to be executed
     * together against ONE connection (see `allowMultiQueries=true` in MySQLBeanFactory) so the
     * TEMPORARY TABLE - which is only visible within the connection/session that created it -
     * remains visible across all of them.
     *
     * @throws IllegalArgumentException if the stream's import type does not contain a primary key.
     */
    fun upsertTable(stream: DestinationStream, sourceTableName: TableName, targetTableName: TableName, cdcHardDeleteEnabled: Boolean): String {
        val importType = stream.tableSchema.importType as Dedupe

        if (importType.primaryKey.isEmpty()) {
            throw IllegalArgumentException("Cannot perform upsert without primary key")
        }

        val primaryKeyTargetColumns = getPrimaryKeysColumnNames(stream).map { quoteIdentifier(it) }
        val cursorTargetColumn = getCursorColumnName(stream)?.let { quoteIdentifier(it) }
        val allTargetColumns = getTargetColumnNamesForStream(stream)

        val stagingTableName = dedupStagingTableName(targetTableName)

        val selectDedupedQuery =
            selectDeduped(primaryKeyTargetColumns, cursorTargetColumn, allTargetColumns, sourceTableName)

        val createStagingTableSql =
            """
            DROP TEMPORARY TABLE IF EXISTS $stagingTableName;
            CREATE TEMPORARY TABLE $stagingTableName AS
            $selectDedupedQuery;
            """

        val cdcDeleteSql =
            cdcDelete(
                stagingTableName,
                cursorTargetColumn,
                targetTableName,
                primaryKeyTargetColumns,
                cdcHardDeleteEnabled,
            )

        val updateExistingRowsSql =
            updateExistingRows(
                stagingTableName,
                targetTableName,
                allTargetColumns,
                primaryKeyTargetColumns,
                cursorTargetColumn,
                cdcHardDeleteEnabled,
            )

        val insertNewRowsSql =
            insertNewRows(stagingTableName, targetTableName, allTargetColumns, primaryKeyTargetColumns, cdcHardDeleteEnabled)

        val dropStagingTableSql = "DROP TEMPORARY TABLE IF EXISTS $stagingTableName;"

        return """
            $createStagingTableSql
            $cdcDeleteSql
            $updateExistingRowsSql
            $insertNewRowsSql
            $dropStagingTableSql
            """
    }

    private fun dedupStagingTableName(targetTableName: TableName): String =
        quoteIdentifier("_ab_dedup_staging_${targetTableName.name}".take(64))

    internal fun insertNewRows(
        stagingTableName: String,
        targetTableName: TableName,
        allTargetColumns: List<String>,
        primaryKeyTargetColumns: List<String>,
        cdcHardDeleteEnabled: Boolean,
    ): String {
        val primaryKeysConditions =
            primaryKeyTargetColumns.joinToString(" AND ") { primaryKey ->
                "${getFullyQualifiedName(targetTableName)}.$primaryKey = $stagingTableName.$primaryKey"
            }

        val skipCdcDeletedClause =
            if (cdcHardDeleteEnabled) "AND $stagingTableName.$DELETED_AT_COLUMN_NAME IS NULL" else ""

        return """
            INSERT INTO ${getFullyQualifiedName(targetTableName)} (
              ${allTargetColumns.joinToString(",\n  ")}
            )
            SELECT
              ${allTargetColumns.joinToString(",\n  ") { "$stagingTableName.$it" }}
            FROM $stagingTableName
            WHERE
              NOT EXISTS (
                SELECT 1
                FROM ${getFullyQualifiedName(targetTableName)}
                WHERE $primaryKeysConditions
              )
              $skipCdcDeletedClause;
        """
    }

    internal fun updateExistingRows(
        stagingTableName: String,
        targetTableName: TableName,
        allTargetColumns: List<String>,
        primaryKeyTargetColumns: List<String>,
        cursorTargetColumn: String?,
        cdcHardDeleteEnabled: Boolean,
    ): String {
        val primaryKeysMatches =
            primaryKeyTargetColumns.joinToString(" AND ") { primaryKey ->
                "target.$primaryKey = $stagingTableName.$primaryKey"
            }

        val cursorComparison = buildCursorComparison(cursorTargetColumn, "target", stagingTableName)

        val updateAssignments =
            allTargetColumns.joinToString(",\n") { columnName -> "target.$columnName = $stagingTableName.$columnName" }

        val skipCdcDeletedClause =
            if (cdcHardDeleteEnabled) "AND $stagingTableName.$DELETED_AT_COLUMN_NAME IS NULL" else ""

        return """
             UPDATE ${getFullyQualifiedName(targetTableName)} AS target
             JOIN $stagingTableName ON $primaryKeysMatches
             SET
                $updateAssignments
             WHERE 1=1
                $skipCdcDeletedClause
                AND ($cursorComparison);
        """
    }

    internal fun cdcDelete(
        stagingTableName: String,
        cursorTargetColumn: String?,
        targetTableName: TableName,
        primaryKeyTargetColumns: List<String>,
        cdcHardDeleteEnabled: Boolean,
    ): String {
        if (!cdcHardDeleteEnabled) {
            return ""
        }

        val primaryKeysMatchingCondition =
            primaryKeyTargetColumns.joinToString(" AND ") { primaryKey -> "target.$primaryKey = $stagingTableName.$primaryKey" }

        val cursorComparison = buildCursorComparison(cursorTargetColumn, "target", stagingTableName)

        return """
            DELETE target FROM ${getFullyQualifiedName(targetTableName)} AS target
            JOIN $stagingTableName ON $primaryKeysMatchingCondition
            WHERE $stagingTableName.$DELETED_AT_COLUMN_NAME IS NOT NULL
                AND ($cursorComparison);
        """
    }

    private fun buildCursorComparison(cursorTargetColumn: String?, targetAlias: String, stagingTableName: String): String {
        val extractedAtColumn = EXTRACTED_AT_COLUMN_NAME
        return if (cursorTargetColumn != null) {
            """
                  $targetAlias.$cursorTargetColumn < $stagingTableName.$cursorTargetColumn
                  OR ($targetAlias.$cursorTargetColumn = $stagingTableName.$cursorTargetColumn AND $targetAlias.$extractedAtColumn < $stagingTableName.$extractedAtColumn)
                  OR ($targetAlias.$cursorTargetColumn IS NULL AND $stagingTableName.$cursorTargetColumn IS NOT NULL)
                  OR ($targetAlias.$cursorTargetColumn IS NULL AND $stagingTableName.$cursorTargetColumn IS NULL AND $targetAlias.$extractedAtColumn < $stagingTableName.$extractedAtColumn)
                """
        } else {
            "$targetAlias.$extractedAtColumn < $stagingTableName.$extractedAtColumn"
        }
    }

    internal fun selectDeduped(
        primaryKeyTargetColumns: List<String>,
        cursorTargetColumn: String?,
        allTargetColumns: List<String>,
        sourceTableName: TableName,
    ): String {
        val cursorOrderClause = cursorTargetColumn?.let { "$it DESC," } ?: ""

        // `row_number` (unquoted) is a MySQL 8 reserved word (added alongside window function
        // support), so the alias must be backtick-quoted - both where it's defined and where it's
        // referenced in the outer WHERE, or MySQL fails with a syntax error right after it.
        val rowNumberAlias = quoteIdentifier("row_number")
        return """
            SELECT ${allTargetColumns.joinToString(", ")}
            FROM (
              SELECT *,
                ROW_NUMBER() OVER (
                  PARTITION BY ${primaryKeyTargetColumns.joinToString(", ")}
                  ORDER BY
                    $cursorOrderClause $EXTRACTED_AT_COLUMN_NAME DESC
                ) AS $rowNumberAlias
              FROM ${getFullyQualifiedName(sourceTableName)}
            ) AS deduplicated
            WHERE $rowNumberAlias = 1
        """
    }

    fun dropTable(tableName: TableName): String = "DROP TABLE IF EXISTS ${getFullyQualifiedName(tableName)};"

    /**
     * Used to clear a dedupe staging/temp table after its contents have already been merged into
     * the real table (see [io.airbyte.integrations.destination.mysql.write.load.MySQLInsertBuffer]'s
     * per-batch incremental merge), so the next batch's `LOAD DATA INFILE` starts from empty and a
     * later merge never reprocesses already-merged rows.
     */
    fun truncateTable(tableName: TableName): String = "TRUNCATE TABLE ${getFullyQualifiedName(tableName)};"

    fun countTable(tableName: TableName): String =
        "SELECT COUNT(*) AS `$COUNT_TOTAL_ALIAS` FROM ${getFullyQualifiedName(tableName)};"

    fun createNamespace(namespace: String): String = "CREATE DATABASE IF NOT EXISTS ${quoteIdentifier(namespace)};"

    fun getGenerationId(tableName: TableName): String =
        "SELECT ${quoteIdentifier(mysqlConfiguration.metaColumns.generationId)} FROM ${getFullyQualifiedName(tableName)} LIMIT 1;"

    fun getTableSchema(tableName: TableName): String =
        """
        SELECT column_name, data_type, is_nullable
        FROM information_schema.columns
        WHERE table_schema = '${escape(tableName.namespace)}'
        AND table_name = '${escape(tableName.name)}'
        ORDER BY ordinal_position;
        """

    /** Next `_seq` value for a table rebuilt from [tableName] (an index-only read of the PRIMARY KEY). */
    fun nextSeq(tableName: TableName): String =
        "SELECT COALESCE(MAX($SEQ_COLUMN_NAME), 0) + 1 FROM ${getFullyQualifiedName(tableName)};"

    fun getPrimaryKeyIndexColumns(tableName: TableName): String = getIndexColumns(PRIMARY_KEY_INDEX_NAME, tableName)

    fun getCursorIndexColumn(tableName: TableName): String = getIndexColumns(CURSOR_INDEX_NAME, tableName)

    private fun getIndexColumns(indexName: String, tableName: TableName): String =
        """
        SELECT column_name
        FROM information_schema.statistics
        WHERE table_schema = '${escape(tableName.namespace)}'
        AND table_name = '${escape(tableName.name)}'
        AND index_name = '${escape(indexName)}'
        ORDER BY seq_in_index;
        """

    fun loadDataInfile(tableName: TableName, filePath: String, columns: List<String>): String {
        val escapedPath = filePath.replace("\\", "\\\\").replace("'", "\\'")
        val colVarDecls = "(" + columns.indices.joinToString(",") { "@c$it" } + ")"
        val colAssignments =
            columns.indices.joinToString(",") { i -> "${quoteIdentifier(columns[i])} = NULLIF(@c$i, '')" }
        return """
            LOAD DATA LOCAL INFILE '$escapedPath' INTO TABLE ${getFullyQualifiedName(tableName)}
            FIELDS TERMINATED BY ',' OPTIONALLY ENCLOSED BY '"' ESCAPED BY '"'
            LINES TERMINATED BY '\r\n'
            $colVarDecls
            SET
            $colAssignments;
            """
    }

    fun matchSchemas(
        tableName: TableName,
        columnsToAdd: Map<String, ColumnType>,
        columnsToRemove: Map<String, ColumnType>,
        columnsToModify: Map<String, ColumnTypeChange>,
        recreatePrimaryKeyIndex: Boolean,
        primaryKeyColumnNames: List<String>,
        finalSchema: Map<String, ColumnType>,
        recreateCursorIndex: Boolean,
        cursorColumnName: String?,
        primaryKeyIndexExists: Boolean = true,
        cursorIndexExists: Boolean = true,
    ): String {
        val clauses = mutableListOf<String>()
        val fullyQualifiedTableName = getFullyQualifiedName(tableName)

        columnsToAdd.forEach { (name, columnType) ->
            // We intentionally don't set NOT NULL: we're adding a new column, and don't know what
            // constitutes a reasonable default for preexisting rows.
            clauses.add("ALTER TABLE $fullyQualifiedTableName ADD COLUMN ${quoteIdentifier(name)} ${columnType.type};")
        }
        columnsToRemove.forEach { (name, _) ->
            clauses.add("ALTER TABLE $fullyQualifiedTableName DROP COLUMN ${quoteIdentifier(name)};")
        }
        columnsToModify.forEach { (name, typeChange) ->
            // MySQL's MODIFY COLUMN has no USING-clause equivalent - it attempts an implicit
            // conversion, which can fail for genuinely incompatible historical data (e.g. a string
            // column containing non-JSON text being widened to JSON). This is a known, documented
            // limitation of MySQL schema evolution vs Postgres.
            clauses.add(
                "ALTER TABLE $fullyQualifiedTableName MODIFY COLUMN ${quoteIdentifier(name)} ${typeChange.newType.type};"
            )
        }

        if (recreatePrimaryKeyIndex) {
            clauses.add(recreatePrimaryKeyIndex(primaryKeyColumnNames, finalSchema, tableName, primaryKeyIndexExists))
        }
        if (recreateCursorIndex) {
            clauses.add(recreateCursorIndex(cursorColumnName, finalSchema, tableName, cursorIndexExists))
        }

        return clauses.joinToString("\n")
    }

    private fun getFullyQualifiedName(tableName: TableName): String =
        "${quoteIdentifier(tableName.namespace)}.${quoteIdentifier(tableName.name)}"

    private fun getTargetColumnNamesForStream(stream: DestinationStream): List<String> {
        val metaColumnNames = columnManager.getMetaColumnNames().map { quoteIdentifier(it) }
        val userColumnNames = getUserColumns(stream).keys.map { quoteIdentifier(it) }
        return metaColumnNames + userColumnNames
    }

    private fun escape(value: String): String = value.replace("'", "''")
}
