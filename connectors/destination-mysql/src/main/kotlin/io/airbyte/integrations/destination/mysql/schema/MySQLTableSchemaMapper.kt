/*
 * Copyright (c) 2026 Airbyte, Inc., all rights reserved.
 */

package io.airbyte.integrations.destination.mysql.schema

import io.airbyte.cdk.load.command.DestinationStream
import io.airbyte.cdk.load.component.ColumnType
import io.airbyte.cdk.load.data.ArrayType
import io.airbyte.cdk.load.data.ArrayTypeWithoutSchema
import io.airbyte.cdk.load.data.BooleanType
import io.airbyte.cdk.load.data.DateType
import io.airbyte.cdk.load.data.FieldType
import io.airbyte.cdk.load.data.IntegerType
import io.airbyte.cdk.load.data.NumberType
import io.airbyte.cdk.load.data.ObjectType
import io.airbyte.cdk.load.data.ObjectTypeWithEmptySchema
import io.airbyte.cdk.load.data.ObjectTypeWithoutSchema
import io.airbyte.cdk.load.data.StringType
import io.airbyte.cdk.load.data.TimeTypeWithTimezone
import io.airbyte.cdk.load.data.TimeTypeWithoutTimezone
import io.airbyte.cdk.load.data.TimestampTypeWithTimezone
import io.airbyte.cdk.load.data.TimestampTypeWithoutTimezone
import io.airbyte.cdk.load.data.UnionType
import io.airbyte.cdk.load.data.UnknownType
import io.airbyte.cdk.load.schema.TableSchemaMapper
import io.airbyte.cdk.load.schema.model.StreamTableSchema
import io.airbyte.cdk.load.schema.model.TableName
import io.airbyte.cdk.load.table.TempTableNameGenerator
import io.airbyte.cdk.load.table.TypingDedupingUtil
import io.airbyte.integrations.destination.mysql.spec.MySQLConfiguration
import io.airbyte.integrations.destination.mysql.sql.MySQLDataType
import io.airbyte.integrations.destination.mysql.write.transform.resolveEncryptedColumns
import jakarta.inject.Singleton
import java.util.concurrent.ConcurrentHashMap

@Singleton
class MySQLTableSchemaMapper(
    private val config: MySQLConfiguration,
    private val tempTableNameGenerator: TempTableNameGenerator,
) : TableSchemaMapper {

    // MySQL has no "schema" concept distinct from "database" - the final table name's namespace
    // IS the database. toFinalSchema() below only receives the already-mapped TableName (not the
    // original stream descriptor), so we cache namespace/name here (keyed by the mapped table
    // name) to resolve which columns are configured for encryption for that stream.
    private val streamDescriptorsByTableName = ConcurrentHashMap<TableName, DestinationStream.Descriptor>()

    override fun toFinalTableName(desc: DestinationStream.Descriptor): TableName {
        val namespace = desc.namespace ?: config.database
        val tableName =
            if (!config.legacyRawTablesOnly) {
                TableName(
                    namespace = namespace.toMysqlCompatibleName(),
                    name = desc.name.toMysqlCompatibleName(),
                )
            } else {
                TableName(
                    namespace = config.internalTableSchema!!.toMysqlCompatibleName(),
                    name =
                        TypingDedupingUtil.concatenateRawTableName(
                                namespace = namespace,
                                name = desc.name,
                            )
                            .toMysqlCompatibleName(),
                )
            }
        streamDescriptorsByTableName[tableName] = desc
        return tableName
    }

    override fun toTempTableName(tableName: TableName): TableName {
        return tempTableNameGenerator.generate(tableName)
    }

    override fun toColumnName(name: String): String {
        return if (!config.legacyRawTablesOnly) {
            name.toMysqlCompatibleName()
        } else {
            // In legacy mode, column names are not transformed
            name
        }
    }

    override fun toColumnType(fieldType: FieldType): ColumnType {
        val mysqlType =
            when (fieldType.type) {
                // Simple types
                BooleanType -> MySQLDataType.BOOLEAN.typeName
                IntegerType -> MySQLDataType.BIGINT.typeName
                NumberType -> MySQLDataType.DECIMAL.typeName
                StringType -> MySQLDataType.TEXT.typeName

                // Temporal types. MySQL has no timezone-aware temporal type, so
                // timezone-carrying values are stored as fixed-format text (matches the old
                // typing-deduping MySQL connector's decision).
                DateType -> MySQLDataType.DATE.typeName
                TimeTypeWithTimezone -> MySQLDataType.VARCHAR_1024.typeName
                TimeTypeWithoutTimezone -> MySQLDataType.TIME.typeName
                TimestampTypeWithTimezone -> MySQLDataType.VARCHAR_1024.typeName
                TimestampTypeWithoutTimezone -> MySQLDataType.DATETIME.typeName

                // Semistructured types
                is ArrayType,
                ArrayTypeWithoutSchema,
                is ObjectType,
                ObjectTypeWithEmptySchema,
                ObjectTypeWithoutSchema,
                is UnionType,
                is UnknownType -> MySQLDataType.JSON.typeName
            }

        return ColumnType(mysqlType, fieldType.nullable)
    }

    override fun toFinalSchema(tableSchema: StreamTableSchema): StreamTableSchema {
        if (config.legacyRawTablesOnly) {
            return StreamTableSchema(
                tableNames = tableSchema.tableNames,
                columnSchema =
                    tableSchema.columnSchema.copy(
                        finalSchema =
                            mapOf(config.metaColumns.data to ColumnType(MySQLDataType.JSON.typeName, false))
                    ),
                importType = tableSchema.importType,
            )
        }

        val encryptedColumns = encryptedColumnsFor(tableSchema)
        if (encryptedColumns.isEmpty()) {
            return tableSchema
        }

        val patchedFinalSchema =
            tableSchema.columnSchema.finalSchema.mapValues { (columnName, columnType) ->
                if (columnName in encryptedColumns) {
                    // Encrypted values are stored as opaque base64 text; always nullable (a NULL
                    // source value stays NULL, unencrypted - see MySQLColumnEncryptor).
                    ColumnType(MySQLDataType.TEXT.typeName, nullable = true)
                } else {
                    columnType
                }
            }

        return StreamTableSchema(
            tableNames = tableSchema.tableNames,
            columnSchema = tableSchema.columnSchema.copy(finalSchema = patchedFinalSchema),
            importType = tableSchema.importType,
        )
    }

    /** Exposed for [io.airbyte.integrations.destination.mysql.check.MySQLOssChecker]. */
    fun encryptedColumnsFor(tableSchema: StreamTableSchema): Set<String> {
        val finalTableName = tableSchema.tableNames.finalTableName ?: return emptySet()
        val desc = streamDescriptorsByTableName[finalTableName] ?: return emptySet()
        return config.columnEncryption.resolveEncryptedColumns(desc.namespace, desc.name)
    }
}
