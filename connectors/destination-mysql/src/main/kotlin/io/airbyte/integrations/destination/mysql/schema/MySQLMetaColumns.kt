/*
 * Copyright (c) 2026 Airbyte, Inc., all rights reserved.
 */

package io.airbyte.integrations.destination.mysql.schema

import io.airbyte.cdk.load.message.Meta

/**
 * Computes this connector's actual DB column names for Airbyte's system/meta columns, using a
 * user-configurable prefix (see `MySqlConfiguration.internalColumnPrefix`) instead of the CDK's
 * hardcoded `"_airbyte"` prefix.
 *
 * IMPORTANT: the CDK itself still hands this connector incoming records keyed by its own FIXED
 * `"_airbyte_*"` names (`Meta.AirbyteMetaFields` in the CDK - not something a connector can
 * change; confirmed by reading the CDK's `Meta.kt` and `JsonConverter.kt` sources). Only the
 * DDL/DB column name is customizable here - [recordKeyFor] translates from a (possibly renamed)
 * DB column name back to the fixed CDK key needed to look up that value in an incoming record's
 * field map. Every place that reads a meta column's value out of a record (not just its DDL/SQL
 * identifier) MUST go through this translation, or that column's data is silently lost.
 */
class MySQLMetaColumns(prefix: String) {
    val rawId = "${prefix}_raw_id"
    val extractedAt = "${prefix}_extracted_at"
    val meta = "${prefix}_meta"
    val generationId = "${prefix}_generation_id"
    val loadedAt = "${prefix}_loaded_at"
    val data = "${prefix}_data"

    /**
     * `BIGINT AUTO_INCREMENT PRIMARY KEY` row sequence, created with every new table (see
     * MySQLDirectLoadSqlGenerator.createTable). Readers such as data-gate can walk a table in
     * insertion order with an index range scan (`where seq > ? order by seq limit n`); the user
     * columns are mostly TEXT and can only take prefix indexes, which cannot serve that ORDER BY.
     *
     * It is deliberately NOT in [schemaModeColumnNames]/[rawModeColumnNames]. Those sets are also
     * the explicit column lists of every write (LOAD DATA, copyTable, upsert), and MySQL must
     * generate this value itself. Schema diffing and describeTable filter it out separately, so it
     * is never dropped as an unknown column. The CDK never sends a value for it. An UPDATE (dedupe
     * merge) keeps a row's seq: seq is insertion order, not last-change order.
     */
    val seq = "${prefix}_seq"

    /** Typed final-table meta columns (matches the CDK's own `Meta.COLUMN_NAMES` set, renamed). */
    val schemaModeColumnNames: Set<String> = setOf(rawId, extractedAt, meta, generationId)

    /** Legacy raw-table-mode meta columns, excluding `data` (handled separately - see [data]). */
    val rawModeColumnNames: Set<String> = setOf(rawId, extractedAt, meta, generationId, loadedAt)

    private val recordKeyByColumnName: Map<String, String> =
        mapOf(
            rawId to Meta.COLUMN_NAME_AB_RAW_ID,
            extractedAt to Meta.COLUMN_NAME_AB_EXTRACTED_AT,
            meta to Meta.COLUMN_NAME_AB_META,
            generationId to Meta.COLUMN_NAME_AB_GENERATION_ID,
        )

    /**
     * Given one of this connector's own (possibly renamed) DB column names, returns the fixed key
     * the CDK actually uses in an incoming record's field map - or the column name unchanged if it
     * isn't one of the 4 meta columns the CDK populates by a fixed key (`loadedAt` and `data` are
     * not looked up this way; see `MySQLRecordFormatter`).
     */
    fun recordKeyFor(dbColumnName: String): String = recordKeyByColumnName[dbColumnName] ?: dbColumnName
}
