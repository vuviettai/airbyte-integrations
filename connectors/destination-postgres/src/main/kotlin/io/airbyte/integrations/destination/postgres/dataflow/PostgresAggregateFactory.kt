/*
 * Copyright (c) 2026 Airbyte, Inc., all rights reserved.
 */

package io.airbyte.integrations.destination.postgres.dataflow

import io.airbyte.cdk.load.dataflow.aggregate.Aggregate
import io.airbyte.cdk.load.dataflow.aggregate.AggregateFactory
import io.airbyte.cdk.load.dataflow.aggregate.StoreKey
import io.airbyte.cdk.load.table.directload.DirectLoadTableExecutionConfig
import io.airbyte.cdk.load.write.StreamStateStore
import io.airbyte.integrations.destination.postgres.client.PostgresAirbyteClient
import io.airbyte.integrations.destination.postgres.crypto.AesGcmCipher
import io.airbyte.integrations.destination.postgres.spec.ColumnEncryptionEnabled
import io.airbyte.integrations.destination.postgres.spec.PostgresConfiguration
import io.airbyte.integrations.destination.postgres.write.load.PostgresInsertBuffer
import io.airbyte.integrations.destination.postgres.write.transform.PostgresColumnEncryptor
import io.airbyte.integrations.destination.postgres.write.transform.resolveEncryptedColumns
import jakarta.inject.Singleton

@Singleton
class PostgresAggregateFactory(
    private val postgresClient: PostgresAirbyteClient,
    private val streamStateStore: StreamStateStore<DirectLoadTableExecutionConfig>,
    private val postgresConfiguration: PostgresConfiguration,
) : AggregateFactory {

    // Constructed once (not per-stream): the same key encrypts every configured column across
    // every stream. `by lazy` avoids paying for key decoding/validation when encryption is
    // disabled (the common case).
    private val cipher: AesGcmCipher? by lazy {
        (postgresConfiguration.columnEncryption as? ColumnEncryptionEnabled)?.let {
            AesGcmCipher(it.encryptionKey)
        }
    }

    override fun create(key: StoreKey): Aggregate {
        val tableName = streamStateStore.get(key)!!.tableName
        val encryptedColumns =
            postgresConfiguration.columnEncryption.resolveEncryptedColumns(key.namespace, key.name)
        val columnEncryptor =
            if (encryptedColumns.isNotEmpty()) PostgresColumnEncryptor(cipher!!, encryptedColumns)
            else null

        val buffer =
            PostgresInsertBuffer(
                tableName = tableName,
                columns = postgresClient.describeTable(tableName),
                postgresClient = postgresClient,
                postgresConfiguration = postgresConfiguration,
                columnEncryptor = columnEncryptor,
            )
        return PostgresAggregate(buffer = buffer)
    }
}
