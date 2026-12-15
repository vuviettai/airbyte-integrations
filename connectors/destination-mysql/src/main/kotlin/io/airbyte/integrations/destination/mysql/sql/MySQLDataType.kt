/*
 * Copyright (c) 2026 Airbyte, Inc., all rights reserved.
 */

package io.airbyte.integrations.destination.mysql.sql

/**
 * MySQL data types for use in SQL DDL statements. These correspond to a subset of MySQL's native
 * SQL data types.
 *
 * A few of these intentionally diverge from the "obvious" Postgres-equivalent mapping, mirroring
 * decisions already made (and shipped) by the old typing-deduping MySQL connector:
 * - MySQL has no timezone-aware temporal type, so [TIMESTAMP_WITH_TIMEZONE] and
 * [TIME_WITH_TIMEZONE] are stored as a fixed-format [VARCHAR].
 * - [TEXT] (not VARCHAR) is used for unbounded string data, since MySQL VARCHAR requires a
 * bounded length.
 */
enum class MySQLDataType(val typeName: String) {
    // Numeric types
    BIGINT("bigint"),
    DECIMAL("decimal(65,30)"),

    // String types
    VARCHAR_1024("varchar(1024)"),
    TEXT("text"),

    // Boolean type (MySQL has no native boolean; this is an alias for tinyint(1))
    BOOLEAN("boolean"),

    // Date & time types
    DATE("date"),
    TIME("time(6)"),
    DATETIME("datetime(6)"),
    // Native MySQL TIMESTAMP (distinct from DATETIME: always stored/read as UTC by the server).
    // Used only for the Airbyte-generated meta columns (_airbyte_extracted_at, _airbyte_loaded_at),
    // matching the old typing-deduping connector's behavior. User TimestampTypeWithTimezone data
    // is stored as VARCHAR_1024 instead, since MySQL has no per-value timezone-aware type.
    TIMESTAMP("timestamp(6)"),

    // Semi-structured types
    JSON("json"),
}
