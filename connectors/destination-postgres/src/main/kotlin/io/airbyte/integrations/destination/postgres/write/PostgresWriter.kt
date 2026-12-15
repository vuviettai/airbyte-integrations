/*
 * Copyright (c) 2026 Airbyte, Inc., all rights reserved.
 */

package io.airbyte.integrations.destination.postgres.write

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
import io.airbyte.integrations.destination.postgres.client.PostgresAirbyteClient
import io.airbyte.integrations.destination.postgres.spec.ColumnEncryptionEnabled
import io.airbyte.integrations.destination.postgres.spec.PostgresConfiguration
import io.airbyte.integrations.destination.postgres.write.transform.resolveEncryptedColumns
import io.github.oshai.kotlinlogging.KotlinLogging
import jakarta.inject.Singleton

private val log = KotlinLogging.logger {}

@Singleton
class PostgresWriter(
    private val catalog: DestinationCatalog,
    private val stateGatherer: DatabaseInitialStatusGatherer<DirectLoadInitialStatus>,
    private val streamStateStore: StreamStateStore<DirectLoadTableExecutionConfig>,
    private val postgresClient: PostgresAirbyteClient,
    private val tempTableNameGenerator: TempTableNameGenerator,
    private val postgresConfiguration: PostgresConfiguration,
) : DestinationWriter {
    private lateinit var initialStatuses: Map<DestinationStream, DirectLoadInitialStatus>

    override suspend fun setup() {
        catalog.streams
            .map { it.tableSchema.tableNames.finalTableName!!.namespace }
            .toSet()
            .forEach { postgresClient.createNamespace(it) }

        catalog.streams
            .map { it.tableSchema.tableNames.tempTableName!!.namespace }
            .toSet()
            .forEach { postgresClient.createNamespace(it) }

        postgresConfiguration.internalTableSchema?.let { postgresClient.createNamespace(it) }

        validateColumnEncryption()

        initialStatuses = stateGatherer.gatherInitialStatus()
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
        // Short-circuit before touching stream.mappedDescriptor at all when encryption isn't
        // configured (the common case): avoids depending on that accessor being available/mocked
        // for every sync, not just ones that actually use this opt-in feature.
        if (postgresConfiguration.columnEncryption !is ColumnEncryptionEnabled) return

        catalog.streams.forEach { stream ->
            // PostgresAggregateFactory and PostgresTableSchemaMapper both resolve encrypted
            // columns against the stream's MAPPED descriptor (DestinationStream.Descriptor is
            // always mapped, per its own documentation) - match that here so validation and the
            // actual write-time encryption agree on which stream a rule applies to.
            val mapped = stream.mappedDescriptor
            val encryptedColumns =
                postgresConfiguration.columnEncryption.resolveEncryptedColumns(mapped.namespace, mapped.name)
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
        val columnNameMapping =
            ColumnNameMapping(stream.tableSchema.columnSchema.inputToFinalColumnNames)

        val isRawTablesMode = postgresConfiguration.legacyRawTablesOnly == true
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
                            postgresClient,
                            postgresClient,
                            streamStateStore,
                        )
                    else ->
                        DirectLoadTableAppendStreamLoader(
                            stream,
                            initialStatus,
                            realTableName = realTableName,
                            tempTableName = tempTableName,
                            columnNameMapping,
                            postgresClient,
                            postgresClient,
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
                            postgresClient,
                            postgresClient,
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
                            postgresClient,
                            postgresClient,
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
