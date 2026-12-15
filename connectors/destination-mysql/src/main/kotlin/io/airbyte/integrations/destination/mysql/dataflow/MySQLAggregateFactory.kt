/*
 * Copyright (c) 2026 Airbyte, Inc., all rights reserved.
 */

package io.airbyte.integrations.destination.mysql.dataflow

import io.airbyte.cdk.load.command.Dedupe
import io.airbyte.cdk.load.command.DestinationCatalog
import io.airbyte.cdk.load.dataflow.aggregate.Aggregate
import io.airbyte.cdk.load.dataflow.aggregate.AggregateFactory
import io.airbyte.cdk.load.dataflow.aggregate.StoreKey
import io.airbyte.cdk.load.table.ColumnNameMapping
import io.airbyte.cdk.load.table.directload.DirectLoadTableExecutionConfig
import io.airbyte.cdk.load.write.StreamStateStore
import io.airbyte.integrations.destination.mysql.client.MySQLAirbyteClient
import io.airbyte.integrations.destination.mysql.crypto.AesGcmCipher
import io.airbyte.integrations.destination.mysql.spec.ColumnEncryptionEnabled
import io.airbyte.integrations.destination.mysql.spec.MySQLConfiguration
import io.airbyte.integrations.destination.mysql.write.load.DedupeMergeContext
import io.airbyte.integrations.destination.mysql.write.load.MySQLInsertBuffer
import io.airbyte.integrations.destination.mysql.write.transform.MySQLColumnEncryptor
import io.airbyte.integrations.destination.mysql.write.transform.resolveEncryptedColumns
import jakarta.inject.Singleton

@Singleton
class MySQLAggregateFactory(
    private val mysqlClient: MySQLAirbyteClient,
    private val streamStateStore: StreamStateStore<DirectLoadTableExecutionConfig>,
    private val mysqlConfiguration: MySQLConfiguration,
    private val catalog: DestinationCatalog,
) : AggregateFactory {

    // Constructed once (not per-stream): the same key encrypts every configured column across
    // every stream. `by lazy` avoids paying for key decoding/validation when encryption is
    // disabled (the common case).
    private val cipher: AesGcmCipher? by lazy {
        (mysqlConfiguration.columnEncryption as? ColumnEncryptionEnabled)?.let {
            AesGcmCipher(it.encryptionKey)
        }
    }

    override fun create(key: StoreKey): Aggregate {
        val tableName = streamStateStore.get(key)!!.tableName
        val encryptedColumns =
            mysqlConfiguration.columnEncryption.resolveEncryptedColumns(key.namespace, key.name)
        val columnEncryptor =
            if (encryptedColumns.isNotEmpty()) MySQLColumnEncryptor(cipher!!, encryptedColumns)
            else null

        val stream = catalog.getStream(name = key.name, namespace = key.namespace)

        // Only PLAIN incremental dedupe (DirectLoadTableDedupStreamLoader, minimumGenerationId ==
        // 0) writes straight into the real table over the course of the sync - matches
        // MySQLWriter.createStreamLoader()'s exact branching. DedupTruncate
        // (DirectLoadTableDedupTruncateStreamLoader, full-refresh + dedupe) must NOT be merged
        // incrementally: its whole point is building a complete fresh copy in a temp table and
        // atomically swapping it in at teardown via overwriteTable() - merging batches into the
        // (soon to be replaced) real table mid-sync would mix stale old rows with new ones and
        // defeat "replace everything" semantics entirely.
        //
        // MySQLWriter.setup() (prepareIncrementalDedupeRealTables) already created/verified the
        // real table's schema for every such stream BEFORE gatherInitialStatus() took its
        // snapshot - see that method's KDoc for why that ordering matters (skipping it would let
        // the stock stream loader's teardown() destructively recreate - and wipe - a table we
        // built up incrementally). So there's nothing left to prepare here.
        val isIncrementalDedupe =
            !mysqlConfiguration.legacyRawTablesOnly &&
                stream.tableSchema.importType is Dedupe &&
                stream.minimumGenerationId == 0L

        val mergeContext =
            if (isIncrementalDedupe) {
                DedupeMergeContext(
                    stream = stream,
                    columnNameMapping =
                        ColumnNameMapping(stream.tableSchema.columnSchema.inputToFinalColumnNames),
                    realTableName = stream.tableSchema.tableNames.finalTableName!!,
                )
            } else {
                null
            }

        val buffer =
            MySQLInsertBuffer(
                tableName = tableName,
                columns = mysqlClient.describeTable(tableName),
                mysqlClient = mysqlClient,
                mysqlConfiguration = mysqlConfiguration,
                columnEncryptor = columnEncryptor,
                dedupeMergeContext = mergeContext,
            )
        return MySQLAggregate(buffer = buffer)
    }
}
