/*
 * Copyright (c) 2026 Airbyte, Inc., all rights reserved.
 */

package io.airbyte.integrations.destination.mysql.write.load

import io.airbyte.cdk.load.data.AirbyteValue
import io.airbyte.cdk.load.data.NullValue
import io.airbyte.cdk.load.data.csv.toCsvValue
import io.airbyte.cdk.load.message.Meta
import io.airbyte.cdk.load.util.Jsons
import io.airbyte.integrations.destination.mysql.schema.MySQLMetaColumns

// The incoming record map is ALWAYS keyed by the CDK's own fixed "_airbyte_*" names, regardless
// of what this connector renames its DB columns to (see MySQLMetaColumns's KDoc) - so this filter
// must stay against the fixed CDK constants, not the (possibly renamed) DB column names.
internal val RAW_META_COLUMNS =
    listOf(
        Meta.COLUMN_NAME_AB_EXTRACTED_AT,
        Meta.COLUMN_NAME_AB_META,
        Meta.COLUMN_NAME_AB_RAW_ID,
        Meta.COLUMN_NAME_AB_GENERATION_ID
    )

interface MySQLRecordFormatter {
    fun format(record: Map<String, AirbyteValue>): List<Any>
}

class MySQLSchemaRecordFormatter(
    private val columns: List<String>,
    private val metaColumns: MySQLMetaColumns,
) : MySQLRecordFormatter {
    override fun format(record: Map<String, AirbyteValue>): List<Any> =
        columns.map { columnName ->
            // For the 4 meta columns, `columnName` is this connector's (possibly renamed) DB
            // column name - translate it back to the fixed key the CDK actually put in `record`.
            // For every other (user) column, recordKeyFor() is a no-op passthrough.
            val recordKey = metaColumns.recordKeyFor(columnName)
            if (record.containsKey(recordKey)) record[recordKey].toCsvValue() else ""
        }
}

class MySQLRawRecordFormatter(
    private val columns: List<String>,
    private val metaColumns: MySQLMetaColumns,
) : MySQLRecordFormatter {

    override fun format(record: Map<String, AirbyteValue>): List<Any> =
        toOutputRecord(record.toMutableMap())

    private fun toOutputRecord(record: MutableMap<String, AirbyteValue>): List<Any> {
        val outputRecord = mutableListOf<Any>()

        val filteredRecord = record.filter { (k, v) -> v !is NullValue && !RAW_META_COLUMNS.contains(k) }
        val jsonData = Jsons.writeValueAsString(filteredRecord)

        columns.forEach { column ->
            when (column) {
                metaColumns.rawId,
                metaColumns.extractedAt,
                metaColumns.meta,
                metaColumns.generationId -> {
                    val extractedValue = record[metaColumns.recordKeyFor(column)]
                    outputRecord.add(extractedValue?.toCsvValue() ?: "")
                }
                metaColumns.loadedAt -> {
                    // loadedAt is nullable and not set during initial insert
                    outputRecord.add("")
                }
                metaColumns.data -> {
                    outputRecord.add(jsonData)
                }
                else -> {
                    outputRecord.add("")
                }
            }
        }

        return outputRecord
    }
}
