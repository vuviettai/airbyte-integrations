/*
 * Copyright (c) 2026 Airbyte, Inc., all rights reserved.
 */

package io.airbyte.integrations.destination.mysql.client

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings
import io.airbyte.cdk.ConfigErrorException
import io.airbyte.cdk.load.command.DestinationStream
import io.airbyte.cdk.load.component.ColumnChangeset
import io.airbyte.cdk.load.component.ColumnType
import io.airbyte.cdk.load.component.ColumnTypeChange
import io.airbyte.cdk.load.component.TableColumns
import io.airbyte.cdk.load.component.TableOperationsClient
import io.airbyte.cdk.load.component.TableSchema
import io.airbyte.cdk.load.component.TableSchemaEvolutionClient
import io.airbyte.cdk.load.schema.model.TableName
import io.airbyte.cdk.load.table.CDC_DELETED_AT_COLUMN
import io.airbyte.cdk.load.table.ColumnNameMapping
import io.airbyte.integrations.destination.mysql.schema.MySQLColumnManager
import io.airbyte.integrations.destination.mysql.spec.MySQLConfiguration
import io.airbyte.integrations.destination.mysql.sql.COUNT_TOTAL_ALIAS
import io.airbyte.integrations.destination.mysql.sql.MySQLDataType
import io.airbyte.integrations.destination.mysql.sql.MySQLDirectLoadSqlGenerator
import io.github.oshai.kotlinlogging.KotlinLogging
import jakarta.inject.Singleton
import java.sql.ResultSet
import java.sql.SQLException
import javax.sql.DataSource

private val log = KotlinLogging.logger {}

/** Normalized (see normalizeMysqlType) DB string types a `text` column may have been narrowed to by hand. */
private val MANUAL_STRING_DB_TYPES =
    setOf(MySQLDataType.VARCHAR_1024.typeName, "char", "tinytext", "mediumtext", "longtext")

@Singleton
@SuppressFBWarnings(
    value = ["SQL_NONCONSTANT_STRING_PASSED_TO_EXECUTE"],
    justification =
        "There is little chance of SQL injection. There is also little need for statement reuse. The basic statement is more readable than the prepared statement."
)
class MySQLAirbyteClient(
    private val dataSource: DataSource,
    private val sqlGenerator: MySQLDirectLoadSqlGenerator,
    private val columnManager: MySQLColumnManager,
    private val mysqlConfiguration: MySQLConfiguration,
) : TableSchemaEvolutionClient, TableOperationsClient {

    // Meta columns honor the user-configurable prefix (see MySQLMetaColumns); the CDK's own
    // Meta.COLUMN_NAMES is a different, fixed-"_airbyte"-prefixed set and must not be used here.
    private val metaColumnNames get() = mysqlConfiguration.metaColumns.schemaModeColumnNames

    companion object {
        private const val COLUMN_NAME_COLUMN = "column_name"
    }

    override suspend fun countTable(tableName: TableName): Long? =
        try {
            executeQuery(sqlGenerator.countTable(tableName)) { resultSet ->
                if (resultSet.next()) resultSet.getLong(COUNT_TOTAL_ALIAS) else 0L
            }
        } catch (e: Exception) {
            log.debug(e) {
                "Table ${tableName.namespace}.${tableName.name} does not exist. Returning a null count to signal a missing table."
            }
            null
        }

    override suspend fun namespaceExists(namespace: String): Boolean {
        return executeQuery(
            """
            SELECT EXISTS(
                SELECT 1 FROM information_schema.schemata
                WHERE schema_name = '${escape(namespace)}'
            )
            """
        ) { rs -> rs.next() && rs.getBoolean(1) }
    }

    override suspend fun tableExists(table: TableName): Boolean {
        return executeQuery(
            """
            SELECT EXISTS(
                SELECT 1 FROM information_schema.tables
                WHERE table_schema = '${escape(table.namespace)}'
                AND table_name = '${escape(table.name)}'
            )
            """
        ) { rs -> rs.next() && rs.getBoolean(1) }
    }

    override suspend fun createNamespace(namespace: String) {
        try {
            execute(sqlGenerator.createNamespace(namespace))
        } catch (e: SQLException) {
            if (e.message?.contains("exists", ignoreCase = true) == true) {
                log.debug(e) { "Database $namespace already exists (race condition), ignoring error" }
            } else {
                throw e
            }
        }
    }

    override suspend fun createTable(
        stream: DestinationStream,
        tableName: TableName,
        columnNameMapping: ColumnNameMapping,
        replace: Boolean
    ) {
        val seqStart = seqStartFor(stream, tableName, replace)
        val (createTableSql, createIndexesSql) = sqlGenerator.createTable(stream, tableName, replace, seqStart)
        execute(createTableSql)
        try {
            execute(createIndexesSql)
        } catch (e: SQLException) {
            if (e.message?.contains("Duplicate", ignoreCase = true) == true ||
                e.message?.contains("exists", ignoreCase = true) == true
            ) {
                log.debug(e) {
                    "Index already exists for table ${tableName.namespace}.${tableName.name} (race condition), ignoring error"
                }
            } else {
                throw e
            }
        }
    }

    /**
     * When a refresh/overwrite builds a new copy of the stream's real table (a temp table later
     * renamed over it, or replace=true on the real table itself), the copy continues the old
     * table's `_seq` (MAX+1) instead of restarting at 1. Otherwise a reader's saved seq cursor would
     * sit past every row of the rebuilt table and silently skip all of them. Returns null (start at
     * 1) for a brand-new stream, a table from before `_seq` existed, or when the lookup fails.
     */
    private suspend fun seqStartFor(stream: DestinationStream, tableName: TableName, replace: Boolean): Long? {
        val seqColumn = mysqlConfiguration.metaColumns.seq
        return try {
            val realTable = stream.tableSchema.tableNames.finalTableName ?: return null
            // CREATE TABLE IF NOT EXISTS on the existing real table is a no-op: nothing to continue
            if (realTable == tableName && !replace) return null
            if (!tableExists(realTable) || seqColumn !in allColumnNames(realTable)) return null
            executeQuery(sqlGenerator.nextSeq(realTable)) { rs -> if (rs.next()) rs.getLong(1) else null }
                ?.also { log.info { "Table ${tableName.namespace}.${tableName.name}: $seqColumn continues at $it (from ${realTable.name})" } }
        } catch (e: Exception) {
            log.warn(e) { "Could not read the current $seqColumn of the real table for ${tableName.name}; the new table starts at 1" }
            null
        }
    }

    override suspend fun overwriteTable(sourceTableName: TableName, targetTableName: TableName) {
        execute(sqlGenerator.overwriteTable(sourceTableName, targetTableName))
    }

    override suspend fun copyTable(
        columnNameMapping: ColumnNameMapping,
        sourceTableName: TableName,
        targetTableName: TableName
    ) {
        val metaColumnNames = columnManager.getMetaColumnNames()
        execute(sqlGenerator.copyTable((metaColumnNames + columnNameMapping.values).toList(), sourceTableName, targetTableName))
    }

    override suspend fun upsertTable(
        stream: DestinationStream,
        columnNameMapping: ColumnNameMapping,
        sourceTableName: TableName,
        targetTableName: TableName
    ) {
        val cdcHardDeleteEnabled =
            stream.tableSchema.columnSchema.inputSchema.containsKey(CDC_DELETED_AT_COLUMN)
        execute(sqlGenerator.upsertTable(stream, sourceTableName, targetTableName, cdcHardDeleteEnabled))
    }

    override suspend fun dropTable(tableName: TableName) {
        execute(sqlGenerator.dropTable(tableName))
    }

    override suspend fun ensureSchemaMatches(
        stream: DestinationStream,
        tableName: TableName,
        columnNameMapping: ColumnNameMapping
    ) {
        val columnsInDb = getColumnsFromDb(tableName)
        val columnsInStream = stream.tableSchema.columnSchema.finalSchema

        val (addedColumns, deletedColumns, modifiedColumns) = generateSchemaChanges(columnsInDb, columnsInStream)

        log.info { "Summary of the table alterations:" }
        log.info { "Added columns: $addedColumns" }
        log.info { "Deleted columns: $deletedColumns" }
        log.info { "Modified columns: $modifiedColumns" }

        val existingPrimaryKeyIndexColumns = getIndexColumns(sqlGenerator.getPrimaryKeyIndexColumns(tableName))
        val existingCursorIndexColumns = getIndexColumns(sqlGenerator.getCursorIndexColumn(tableName))

        execute(
            sqlGenerator.matchSchemas(
                tableName = tableName,
                columnsToAdd = addedColumns,
                columnsToRemove = deletedColumns,
                columnsToModify = modifiedColumns,
                recreatePrimaryKeyIndex = shouldRecreatePrimaryKeyIndex(stream, existingPrimaryKeyIndexColumns),
                primaryKeyColumnNames = stream.tableSchema.getPrimaryKey().flatten(),
                finalSchema = columnsInStream,
                recreateCursorIndex = shouldRecreateCursorIndex(stream, existingCursorIndexColumns),
                cursorColumnName = stream.tableSchema.getCursor().firstOrNull(),
                primaryKeyIndexExists = existingPrimaryKeyIndexColumns.isNotEmpty(),
                cursorIndexExists = existingCursorIndexColumns.isNotEmpty(),
            )
        )
    }

    override suspend fun discoverSchema(tableName: TableName): TableSchema {
        val columnsInDb = getColumnsFromDbForDiscovery(tableName)
        val hasAllAirbyteColumns = columnsInDb.keys.containsAll(metaColumnNames)

        if (!hasAllAirbyteColumns) {
            val message =
                "The target table ($tableName) already exists in the destination, but does not contain Airbyte's internal columns. Airbyte can only sync to Airbyte-controlled tables. To fix this error, you must either delete the target table or add a prefix in the connection configuration in order to sync to a separate table in the destination."
            log.error { message }
            throw ConfigErrorException(message)
        }

        val userColumns = columnsInDb.filterKeys { it !in metaColumnNames && it != mysqlConfiguration.metaColumns.seq }
        return TableSchema(userColumns)
    }

    override fun computeSchema(stream: DestinationStream, columnNameMapping: ColumnNameMapping): TableSchema {
        return TableSchema(stream.tableSchema.columnSchema.finalSchema)
    }

    override suspend fun applyChangeset(
        stream: DestinationStream,
        columnNameMapping: ColumnNameMapping,
        tableName: TableName,
        expectedColumns: TableColumns,
        columnChangeset: ColumnChangeset
    ) {
        val columnsToChange = filterManualStringOverrides(columnChangeset.columnsToChange)
        if (
            columnChangeset.columnsToAdd.isNotEmpty() ||
                columnChangeset.columnsToDrop.isNotEmpty() ||
                columnsToChange.isNotEmpty()
        ) {
            log.info { "Summary of the table alterations:" }
            log.info { "Added columns: ${columnChangeset.columnsToAdd}" }
            log.info { "Deleted columns: ${columnChangeset.columnsToDrop}" }
            log.info { "Modified columns: $columnsToChange" }

            execute(
                sqlGenerator.matchSchemas(
                    tableName = tableName,
                    columnsToAdd = columnChangeset.columnsToAdd,
                    columnsToRemove = columnChangeset.columnsToDrop,
                    columnsToModify = columnsToChange,
                    recreatePrimaryKeyIndex = false,
                    primaryKeyColumnNames = emptyList(),
                    finalSchema = emptyMap(),
                    recreateCursorIndex = false,
                    cursorColumnName = null,
                )
            )
        }
    }

    private fun getColumnsFromDbForDiscovery(tableName: TableName): Map<String, ColumnType> =
        executeQuery(sqlGenerator.getTableSchema(tableName)) { rs ->
            val columnsInDb: MutableMap<String, ColumnType> = mutableMapOf()
            while (rs.next()) {
                val columnName = rs.getString(COLUMN_NAME_COLUMN)
                val dataType = rs.getString("data_type")
                val isNullable = rs.getString("is_nullable") == "YES"
                columnsInDb[columnName] = ColumnType(normalizeMysqlType(dataType), isNullable)
            }
            columnsInDb
        }

    private fun shouldRecreatePrimaryKeyIndex(stream: DestinationStream, existingPrimaryKeyIndexColumns: List<String>): Boolean {
        val streamPrimaryKeys = sqlGenerator.getPrimaryKeysColumnNames(stream)
        if (streamPrimaryKeys.isEmpty()) return false

        return (existingPrimaryKeyIndexColumns != streamPrimaryKeys).also { shouldRecreate ->
            if (shouldRecreate) {
                log.info { "Primary key columns changed from $existingPrimaryKeyIndexColumns to $streamPrimaryKeys" }
            } else {
                log.info { "Primary keys unchanged, no need to (re)create index" }
            }
        }
    }

    private fun shouldRecreateCursorIndex(stream: DestinationStream, existingCursorIndexColumns: List<String>): Boolean {
        val streamCursor = sqlGenerator.getCursorColumnName(stream) ?: return false
        val existingCursorIndexColumn = existingCursorIndexColumns.firstOrNull()

        return (existingCursorIndexColumn != streamCursor).also { shouldRecreate ->
            if (shouldRecreate) {
                log.info { "Cursor column changed from $existingCursorIndexColumn to $streamCursor" }
            } else {
                log.info { "Cursor unchanged, no need to (re)create index" }
            }
        }
    }

    private fun getIndexColumns(sql: String): List<String> =
        executeQuery(sql) { resultSet ->
            val columns = mutableListOf<String>()
            while (resultSet.next()) {
                columns.add(resultSet.getString(COLUMN_NAME_COLUMN))
            }
            columns
        }

    internal fun getColumnsFromDb(tableName: TableName): Map<String, ColumnType> =
        executeQuery(sqlGenerator.getTableSchema(tableName)) { rs ->
            val columnsInDb = mutableMapOf<String, ColumnType>()
            val defaultColumnNames = columnManager.getMetaColumnNames() + mysqlConfiguration.metaColumns.seq
            while (rs.next()) {
                val columnName = rs.getString(COLUMN_NAME_COLUMN)
                if (defaultColumnNames.contains(columnName)) continue
                val dataType = rs.getString("data_type")
                val isNullable = rs.getString("is_nullable") == "YES"
                columnsInDb[columnName] = ColumnType(normalizeMysqlType(dataType), isNullable)
            }
            columnsInDb
        }

    /**
     * Normalizes MySQL type names from information_schema.columns.data_type to match the type
     * names used in DDL statements (see [io.airbyte.integrations.destination.mysql.sql.MySQLDataType]).
     * `information_schema.columns.data_type` returns the bare type name without length/precision
     * (e.g. "varchar", "decimal", "timestamp"), which already matches our DDL type names except
     * where a DDL type name embeds a fixed length/precision (varchar(1024), decimal(65,30)).
     */
    private fun normalizeMysqlType(mysqlType: String): String =
        when (mysqlType.lowercase()) {
            "varchar" -> "varchar(1024)"
            "decimal" -> "decimal(65,30)"
            "timestamp" -> "timestamp(6)"
            "time" -> "time(6)"
            "datetime" -> "datetime(6)"
            else -> mysqlType.lowercase()
        }

    internal fun generateSchemaChanges(
        columnsInDb: Map<String, ColumnType>,
        columnsInStream: Map<String, ColumnType>
    ): Triple<Map<String, ColumnType>, Map<String, ColumnType>, Map<String, ColumnTypeChange>> {
        val addedColumns = columnsInStream.filterKeys { it !in columnsInDb.keys }
        val deletedColumns = columnsInDb.filterKeys { it !in columnsInStream.keys }

        val modifiedColumns = mutableMapOf<String, ColumnTypeChange>()
        columnsInStream.forEach { (name, streamType) ->
            val dbType = columnsInDb[name]
            if (dbType != null && dbType.type != streamType.type && !isManualStringOverride(dbType, streamType)) {
                modifiedColumns[name] = ColumnTypeChange(originalType = dbType, newType = streamType)
            }
        }

        return Triple(addedColumns, deletedColumns, modifiedColumns)
    }

    /**
     * A plain `string` stream column maps to `text`, which MySQL can only index with a key prefix.
     * DBAs therefore often narrow such a column by hand (e.g. `varchar(64)`) to index it fully.
     * Converting it back to `text` on every sync would fail with MySQL error 1170 ("BLOB/TEXT
     * column used in key specification without a key length") as soon as the column is indexed,
     * so a column that is already some other string type in the DB is left exactly as it is.
     * Values longer than the narrowed length are the DBA's responsibility.
     */
    internal fun isManualStringOverride(dbType: ColumnType, streamType: ColumnType): Boolean =
        streamType.type == MySQLDataType.TEXT.typeName && dbType.type in MANUAL_STRING_DB_TYPES

    private fun filterManualStringOverrides(changes: Map<String, ColumnTypeChange>): Map<String, ColumnTypeChange> =
        changes.filterNot { (name, change) ->
            isManualStringOverride(change.originalType, change.newType).also { skipped ->
                if (skipped) log.info { "Keeping manually-set type ${change.originalType.type} for string column $name" }
            }
        }

    override suspend fun getGenerationId(tableName: TableName): Long =
        try {
            executeQuery(sqlGenerator.getGenerationId(tableName)) { resultSet ->
                if (resultSet.next()) resultSet.getLong(mysqlConfiguration.metaColumns.generationId)
                else {
                    log.warn { "No generation ID found for table $tableName, returning 0" }
                    0L
                }
            }
        } catch (e: Exception) {
            log.error(e) { "Failed to retrieve the generation ID for table $tableName" }
            0L
        }

    /**
     * The table's writable columns, in table order: the LOAD DATA column list and CSV layout of
     * MySQLInsertBuffer. The `_seq` column is left out because MySQL generates it.
     */
    fun describeTable(tableName: TableName): List<String> =
        allColumnNames(tableName).filter { it != mysqlConfiguration.metaColumns.seq }

    private fun allColumnNames(tableName: TableName): List<String> =
        executeQuery(sqlGenerator.getTableSchema(tableName)) { resultSet ->
            val columns = mutableListOf<String>()
            while (resultSet.next()) {
                columns.add(resultSet.getString(COLUMN_NAME_COLUMN))
            }
            columns
        }

    fun loadDataLocalInfile(tableName: TableName, filePath: String, columns: List<String>) {
        execute(sqlGenerator.loadDataInfile(tableName, filePath, columns))
    }

    fun truncateTable(tableName: TableName) {
        execute(sqlGenerator.truncateTable(tableName))
    }

    private fun execute(query: String) {
        // Unlike Postgres's generator (which always wraps DDL in BEGIN/COMMIT, so an empty
        // changeset still yields valid, harmless SQL), MySqlDirectLoadSqlGenerator.matchSchemas()
        // can return a genuinely empty string when there's nothing to change - MySQL's JDBC
        // driver rejects an empty query outright ("Can not issue empty query"), so guard here
        // rather than at every call site.
        if (query.isBlank()) {
            log.debug { "Skipping execute(): nothing to run." }
            return
        }
        log.info { query.trimIndent() }
        try {
            dataSource.connection.use { connection ->
                connection.createStatement().use { it.execute(query) }
            }
        } catch (e: SQLException) {
            if (e.message?.contains("foreign key constraint", ignoreCase = true) == true) {
                val message =
                    "Failed to modify table because another table's foreign key constraint depends on it. " +
                        "Original error: ${e.message}\n\n" +
                        "MySQL does not support DROP ... CASCADE. You must manually drop or alter the " +
                        "dependent foreign key constraint before running the sync again."
                log.error { message }
                throw ConfigErrorException(message, e)
            }
            throw e
        }
    }

    private fun <T> executeQuery(query: String, resultProcessor: (ResultSet) -> T): T {
        log.info { query.trimIndent() }
        return dataSource.connection.use { connection ->
            connection.createStatement().use {
                it.executeQuery(query).use { resultSet -> resultProcessor(resultSet) }
            }
        }
    }

    private fun escape(value: String): String = value.replace("'", "''")
}
