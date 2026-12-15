/*
 * Copyright (c) 2026 Airbyte, Inc., all rights reserved.
 */

package io.airbyte.integrations.destination.mysql.write

import io.airbyte.cdk.ConfigErrorException
import io.airbyte.cdk.SystemErrorException
import io.airbyte.cdk.load.command.Dedupe
import io.airbyte.cdk.load.command.DestinationCatalog
import io.airbyte.cdk.load.command.DestinationStream
import io.airbyte.cdk.load.table.ColumnNameMapping
import io.airbyte.cdk.load.table.DatabaseInitialStatusGatherer
import io.airbyte.cdk.load.table.TempTableNameGenerator
import io.airbyte.cdk.load.table.directload.DirectLoadInitialStatus
import io.airbyte.cdk.load.table.directload.DirectLoadTableAppendStreamLoader
import io.airbyte.cdk.load.table.directload.DirectLoadTableAppendTruncateStreamLoader
import io.airbyte.cdk.load.table.directload.DirectLoadTableDedupStreamLoader
import io.airbyte.cdk.load.table.directload.DirectLoadTableDedupTruncateStreamLoader
import io.airbyte.cdk.load.table.directload.DirectLoadTableExecutionConfig
import io.airbyte.cdk.load.write.DestinationWriter
import io.airbyte.cdk.load.write.StreamLoader
import io.airbyte.cdk.load.write.StreamStateStore
import io.airbyte.integrations.destination.mysql.client.MySQLAirbyteClient
import io.airbyte.integrations.destination.mysql.spec.MySQLConfiguration
import io.airbyte.integrations.destination.mysql.write.transform.resolveEncryptedColumns
import io.github.oshai.kotlinlogging.KotlinLogging
import jakarta.inject.Singleton

private val log = KotlinLogging.logger {}

@Singleton
class MySQLWriter(
    private val catalog: DestinationCatalog,
    private val stateGatherer: DatabaseInitialStatusGatherer<DirectLoadInitialStatus>,
    private val streamStateStore: StreamStateStore<DirectLoadTableExecutionConfig>,
    private val mysqlClient: MySQLAirbyteClient,
    private val tempTableNameGenerator: TempTableNameGenerator,
    private val mysqlConfiguration: MySQLConfiguration,
) : DestinationWriter {
    private lateinit var initialStatuses: Map<DestinationStream, DirectLoadInitialStatus>

    override suspend fun setup() {
        catalog.streams
            .map { it.tableSchema.tableNames.finalTableName!!.namespace }
            .toSet()
            .forEach { mysqlClient.createNamespace(it) }

        catalog.streams
            .map { it.tableSchema.tableNames.tempTableName!!.namespace }
            .toSet()
            .forEach { mysqlClient.createNamespace(it) }

        mysqlConfiguration.internalTableSchema?.let { mysqlClient.createNamespace(it) }

        validateColumnEncryption()
        prepareIncrementalDedupeRealTables()

        initialStatuses = stateGatherer.gatherInitialStatus()
    }

    /**
     * For plain incremental Dedupe streams (minimumGenerationId == 0 - matches
     * createStreamLoader()'s branching), MySqlAggregateFactory merges each batch straight into the
     * real table as the sync runs, instead of waiting for the stock
     * DirectLoadTableDedupStreamLoader's single teardown-time merge (see MySqlInsertBuffer's
     * per-batch merge+truncate). That loader's `teardown()` decides whether to
     * `ensureSchemaMatches` or destructively `createTable(replace=true)` the real table based on
     * `initialStatus.realTable`, a snapshot taken by `stateGatherer.gatherInitialStatus()` BELOW,
     * at the START of the sync. If the real table doesn't exist yet at that snapshot, but our
     * per-batch merges create it and fill it with data mid-sync, the stock loader still thinks (at
     * teardown) that it's never been created - and destructively drops + recreates it, discarding
     * everything we just wrote. Running CREATE TABLE (or ensureSchemaMatches, if it already exists)
     * HERE - before gatherInitialStatus() takes its snapshot - keeps that snapshot accurate and
     * avoids that data loss entirely.
     */
    private suspend fun prepareIncrementalDedupeRealTables() {
        catalog.streams.forEach { stream ->
            val isIncrementalDedupe =
                !mysqlConfiguration.legacyRawTablesOnly &&
                    stream.tableSchema.importType is Dedupe &&
                    stream.minimumGenerationId == 0L
            if (!isIncrementalDedupe) return@forEach

            val realTableName = stream.tableSchema.tableNames.finalTableName!!
            val columnNameMapping = ColumnNameMapping(stream.tableSchema.columnSchema.inputToFinalColumnNames)

            if (mysqlClient.tableExists(realTableName)) {
                // ensureSchemaMatches() only diffs USER columns - it can never add or rename meta
                // columns, so a table created under a different `internal_column_prefix` (or by an
                // older connector version) won't have the currently-expected ones. Fail with a
                // clear, actionable message here instead of a cryptic "Unknown column" SQL error
                // surfacing later from deep inside the merge SQL.
                val existingColumns = mysqlClient.describeTable(realTableName).toSet()
                val expectedMetaColumns = mysqlConfiguration.metaColumns.schemaModeColumnNames
                val missingMetaColumns = expectedMetaColumns - existingColumns
                if (missingMetaColumns.isNotEmpty()) {
                    throw ConfigErrorException(
                        "Table ${realTableName.namespace}.${realTableName.name} already exists but " +
                            "is missing expected system column(s) $missingMetaColumns. This usually " +
                            "means the \"Internal Column Prefix\" setting was changed (or this " +
                            "connector was upgraded to a version that introduced it) after this " +
                            "table was already created under a different prefix. Changing the " +
                            "column prefix for an already-synced stream isn't supported " +
                            "automatically - run a full refresh (reset) for this stream, or " +
                            "manually drop the table, then sync again."
                    )
                }
                mysqlClient.ensureSchemaMatches(stream, realTableName, columnNameMapping)
            } else {
                // replace=true is a defensive `DROP TABLE IF EXISTS` ahead of `CREATE TABLE IF NOT
                // EXISTS` - a no-op in practice since tableExists() just confirmed nothing is
                // there yet. Matches the stock DirectLoadTable*StreamLoader convention.
                mysqlClient.createTable(stream, realTableName, columnNameMapping, replace = true)
            }
        }
    }

    /**
     * Validates `column_encryption` config against the REAL catalog. This can't happen at
     * `check()` time (the check operation runs without a catalog - `check()` only ever sees a
     * synthetic throwaway stream, never the connection's actual streams/schemas), so it has to
     * happen here, at write-setup, before any records are processed. Two failure modes are severe
     * enough to fail the whole sync rather than just log a warning:
     * 1. A configured (stream, column) pair that doesn't exist in that stream's resolved schema -
     * silently writing plaintext while the user believes it's encrypted would be worse than
     * failing loudly.
     * 2. A configured encrypted column that is also a primary key or cursor field for a Dedupe
     * stream - AES-GCM's random nonce means upsert matching would never see two encryptions of the
     * same logical key as equal, silently producing duplicate rows instead of updates.
     */
    private fun validateColumnEncryption() {
        catalog.streams.forEach { stream ->
            // MySQLAggregateFactory and MySQLTableSchemaMapper both resolve encrypted columns
            // against the stream's MAPPED descriptor (DestinationStream.Descriptor is always
            // mapped, per its own documentation) - match that here so validation and the actual
            // write-time encryption agree on which stream a rule applies to.
            val mapped = stream.mappedDescriptor
            val encryptedColumns =
                mysqlConfiguration.columnEncryption.resolveEncryptedColumns(mapped.namespace, mapped.name)
            if (encryptedColumns.isEmpty()) return@forEach

            val finalColumnNames = stream.tableSchema.columnSchema.finalSchema.keys
            val unknownColumns = encryptedColumns - finalColumnNames
            if (unknownColumns.isNotEmpty()) {
                throw ConfigErrorException(
                    "column_encryption references column(s) $unknownColumns on stream " +
                        "${mapped.namespace}.${mapped.name}, but that stream has no such column(s). " +
                        "Known columns: $finalColumnNames"
                )
            }

            if (stream.tableSchema.importType is Dedupe) {
                val keyColumns =
                    (stream.tableSchema.getPrimaryKey().flatten() + stream.tableSchema.getCursor()).toSet()
                val forbidden = encryptedColumns.intersect(keyColumns)
                if (forbidden.isNotEmpty()) {
                    throw ConfigErrorException(
                        "column_encryption cannot encrypt column(s) $forbidden on stream " +
                            "${mapped.namespace}.${mapped.name}: they are used as a primary key or cursor " +
                            "for deduplication, and AES-GCM's random nonce means two encryptions of " +
                            "the same value never match, which would break upsert matching and " +
                            "produce duplicate rows instead of updates."
                    )
                }
            }
        }
    }

    override fun createStreamLoader(stream: DestinationStream): StreamLoader {
        val initialStatus = initialStatuses[stream]!!
        val realTableName = stream.tableSchema.tableNames.finalTableName!!

        val tempTableName = tempTableNameGenerator.generate(realTableName)
        val columnNameMapping = ColumnNameMapping(stream.tableSchema.columnSchema.inputToFinalColumnNames)

        val isRawTablesMode = mysqlConfiguration.legacyRawTablesOnly
        if (isRawTablesMode && stream.tableSchema.importType is Dedupe) {
            log.warn { "Dedupe mode is not supported in raw tables mode. Falling back to Append." }
        }
        val useDedupe = !isRawTablesMode && stream.tableSchema.importType is Dedupe

        return when (stream.minimumGenerationId) {
            0L ->
                when {
                    useDedupe ->
                        DirectLoadTableDedupStreamLoader(
                            stream,
                            initialStatus,
                            realTableName = realTableName,
                            tempTableName = tempTableName,
                            columnNameMapping,
                            mysqlClient,
                            mysqlClient,
                            streamStateStore,
                        )
                    else ->
                        DirectLoadTableAppendStreamLoader(
                            stream,
                            initialStatus,
                            realTableName = realTableName,
                            tempTableName = tempTableName,
                            columnNameMapping,
                            mysqlClient,
                            mysqlClient,
                            streamStateStore,
                        )
                }
            stream.generationId ->
                when {
                    useDedupe ->
                        DirectLoadTableDedupTruncateStreamLoader(
                            stream,
                            initialStatus,
                            realTableName = realTableName,
                            tempTableName = tempTableName,
                            columnNameMapping,
                            mysqlClient,
                            mysqlClient,
                            streamStateStore,
                            tempTableNameGenerator,
                        )
                    else ->
                        DirectLoadTableAppendTruncateStreamLoader(
                            stream,
                            initialStatus,
                            realTableName = realTableName,
                            tempTableName = tempTableName,
                            columnNameMapping,
                            mysqlClient,
                            mysqlClient,
                            streamStateStore,
                        )
                }
            else ->
                throw SystemErrorException(
                    "Cannot execute a hybrid refresh - current generation ${stream.generationId}; minimum generation ${stream.minimumGenerationId}"
                )
        }
    }
}
