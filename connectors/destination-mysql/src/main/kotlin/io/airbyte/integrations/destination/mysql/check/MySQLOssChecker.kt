/*
 * Copyright (c) 2026 Airbyte, Inc., all rights reserved.
 */

package io.airbyte.integrations.destination.mysql.check

import io.airbyte.cdk.command.AIRBYTE_CLOUD_ENV
import io.airbyte.cdk.load.check.DestinationChecker
import io.airbyte.cdk.load.command.Append
import io.airbyte.cdk.load.command.DestinationStream
import io.airbyte.cdk.load.command.NamespaceMapper
import io.airbyte.cdk.load.data.AirbyteValue
import io.airbyte.cdk.load.data.FieldType
import io.airbyte.cdk.load.data.ObjectType
import io.airbyte.cdk.load.data.StringType
import io.airbyte.cdk.load.message.Meta
import io.airbyte.cdk.load.schema.model.ColumnSchema
import io.airbyte.cdk.load.schema.model.StreamTableSchema
import io.airbyte.cdk.load.schema.model.TableName
import io.airbyte.cdk.load.schema.model.TableNames
import io.airbyte.cdk.load.table.ColumnNameMapping
import io.airbyte.integrations.destination.mysql.client.MySQLAirbyteClient
import io.airbyte.integrations.destination.mysql.spec.MySQLConfiguration
import io.airbyte.integrations.destination.mysql.write.load.MySQLInsertBuffer
import io.micronaut.context.annotation.Requires
import jakarta.inject.Singleton
import java.time.OffsetDateTime
import java.util.UUID
import kotlinx.coroutines.runBlocking

internal const val CHECK_COLUMN_NAME = "test_key"

@Singleton
@Requires(notEnv = [AIRBYTE_CLOUD_ENV])
class MySQLOssChecker(
    private val mysqlAirbyteClient: MySQLAirbyteClient,
    private val mysqlConfiguration: MySQLConfiguration,
) : DestinationChecker {

    override fun check() {
        val data =
            mapOf(
                Meta.AirbyteMetaFields.RAW_ID.fieldName to AirbyteValue.from(UUID.randomUUID().toString()),
                Meta.AirbyteMetaFields.EXTRACTED_AT.fieldName to AirbyteValue.from(OffsetDateTime.now()),
                Meta.AirbyteMetaFields.META.fieldName to AirbyteValue.from(emptyMap<String, String>()),
                Meta.AirbyteMetaFields.GENERATION_ID.fieldName to AirbyteValue.from(0),
                CHECK_COLUMN_NAME to AirbyteValue.from("test-value")
            )
        // MySQL has no schema-within-database concept: the configured database IS the namespace.
        val outputNamespace = mysqlConfiguration.database
        val tableName =
            "_airbyte_connection_test_${UUID.randomUUID().toString().replace("-".toRegex(), "")}"
        val qualifiedTableName = TableName(namespace = outputNamespace, name = tableName)
        val tempTableName = TableName(namespace = outputNamespace, name = "${tableName}_tmp")
        val checkSchema =
            ObjectType(linkedMapOf(CHECK_COLUMN_NAME to FieldType(StringType, nullable = false)))
        val destinationStream =
            DestinationStream(
                unmappedNamespace = outputNamespace,
                unmappedName = tableName,
                generationId = 0L,
                minimumGenerationId = 0L,
                syncId = 0L,
                namespaceMapper = NamespaceMapper(),
                tableSchema =
                    StreamTableSchema(
                        tableNames =
                            TableNames(finalTableName = qualifiedTableName, tempTableName = tempTableName),
                        columnSchema =
                            ColumnSchema(
                                inputSchema = checkSchema.properties,
                                inputToFinalColumnNames = mapOf(CHECK_COLUMN_NAME to CHECK_COLUMN_NAME),
                                finalSchema = emptyMap(),
                            ),
                        importType = Append,
                    ),
            )
        runBlocking {
            try {
                mysqlAirbyteClient.createNamespace(outputNamespace)
                mysqlAirbyteClient.createTable(
                    stream = destinationStream,
                    tableName = qualifiedTableName,
                    columnNameMapping = ColumnNameMapping(emptyMap()),
                    replace = true,
                )

                val columns = mysqlAirbyteClient.describeTable(qualifiedTableName)
                val mysqlInsertBuffer =
                    MySQLInsertBuffer(
                        tableName = qualifiedTableName,
                        columns = columns,
                        mysqlClient = mysqlAirbyteClient,
                        mysqlConfiguration = mysqlConfiguration,
                    )

                mysqlInsertBuffer.accumulate(data)
                mysqlInsertBuffer.flush()
                val tableCount = mysqlAirbyteClient.countTable(qualifiedTableName)
                require(tableCount == 1L) {
                    "Failed to insert expected rows into check table. Actual written: $tableCount. " +
                        "If this failure mentions LOAD DATA LOCAL INFILE or local_infile, the MySQL " +
                        "server (or the JDBC driver) has local file loading disabled - as an admin " +
                        "user, run \"SET GLOBAL local_infile = true\" on the server before syncing."
                }
            } finally {
                mysqlAirbyteClient.dropTable(qualifiedTableName)
            }
        }
    }
}
