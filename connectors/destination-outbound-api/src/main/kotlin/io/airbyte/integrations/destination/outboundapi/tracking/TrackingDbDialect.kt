/*
 * Copyright (c) 2026 Airbyte, Inc., all rights reserved.
 */

package io.airbyte.integrations.destination.outboundapi.tracking

import java.sql.Connection

/**
 * SQL differences between the engines the tracking store can run on. Two tables:
 * `<table>` - one row per (target, stream, record_key): last outcome, content hash, attempts, retry schedule and,
 * only while RETRY, the item to re-send; `<table>_call` - one row per HTTP request (call log).
 */
sealed interface TrackingDbDialect {
    val driverClassName: String

    fun jdbcUrl(host: String, port: Int, database: String): String

    fun qualified(schema: String, table: String): String

    fun ensureSchema(connection: Connection, schema: String, table: String, callTable: String)

    /** Positional: target, stream, record_key, payload_hash, status, attempts, http_status, last_error, receipt,
     *  next_retry_at, item_json, at(first_attempt_at), at(last_attempt_at), delivered_at. */
    fun upsertSql(table: String): String

    companion object {
        fun forType(type: DbType): TrackingDbDialect =
            when (type) {
                DbType.POSTGRES -> PostgresDialect
                DbType.MYSQL -> MySqlDialect
            }
    }
}

private object PostgresDialect : TrackingDbDialect {
    override val driverClassName = "org.postgresql.Driver"

    override fun jdbcUrl(host: String, port: Int, database: String) = "jdbc:postgresql://$host:$port/$database"

    override fun qualified(schema: String, table: String) = "\"$schema\".\"$table\""

    override fun ensureSchema(connection: Connection, schema: String, table: String, callTable: String) {
        val t = qualified(schema, table)
        val c = qualified(schema, callTable)
        connection.createStatement().use { st ->
            st.execute("CREATE SCHEMA IF NOT EXISTS \"$schema\"")
            st.execute(
                """
                CREATE TABLE IF NOT EXISTS $t (
                    target VARCHAR(100) NOT NULL,
                    stream VARCHAR(150) NOT NULL,
                    record_key VARCHAR(255) NOT NULL,
                    payload_hash VARCHAR(64) NOT NULL,
                    status VARCHAR(16) NOT NULL,
                    attempts INTEGER NOT NULL DEFAULT 0,
                    http_status INTEGER,
                    last_error TEXT,
                    receipt VARCHAR(255),
                    next_retry_at TIMESTAMP,
                    item_json TEXT,
                    first_attempt_at TIMESTAMP NOT NULL,
                    last_attempt_at TIMESTAMP NOT NULL,
                    delivered_at TIMESTAMP,
                    PRIMARY KEY (target, stream, record_key)
                )
                """.trimIndent()
            )
            st.execute("CREATE INDEX IF NOT EXISTS idx_${table}_retry ON $t (status, next_retry_at)")
            st.execute("CREATE INDEX IF NOT EXISTS idx_${table}_last ON $t (target, last_attempt_at)")
            st.execute(
                """
                CREATE TABLE IF NOT EXISTS $c (
                    id BIGSERIAL PRIMARY KEY,
                    target VARCHAR(100) NOT NULL,
                    items INTEGER NOT NULL,
                    success_items INTEGER NOT NULL,
                    outcome VARCHAR(16) NOT NULL,
                    http_status INTEGER,
                    error TEXT,
                    rejected_count INTEGER,
                    request_body TEXT,
                    response_body TEXT,
                    duration_ms BIGINT NOT NULL,
                    called_at TIMESTAMP NOT NULL
                )
                """.trimIndent()
            )
            st.execute("CREATE INDEX IF NOT EXISTS idx_${callTable}_target_at ON $c (target, called_at)")
        }
    }

    override fun upsertSql(table: String) =
        """
        INSERT INTO $table (target, stream, record_key, payload_hash, status, attempts, http_status, last_error, receipt,
                            next_retry_at, item_json, first_attempt_at, last_attempt_at, delivered_at)
        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
        ON CONFLICT (target, stream, record_key) DO UPDATE SET
            payload_hash = EXCLUDED.payload_hash, status = EXCLUDED.status, attempts = EXCLUDED.attempts,
            http_status = EXCLUDED.http_status, last_error = EXCLUDED.last_error,
            receipt = COALESCE(EXCLUDED.receipt, $table.receipt), next_retry_at = EXCLUDED.next_retry_at,
            item_json = EXCLUDED.item_json, last_attempt_at = EXCLUDED.last_attempt_at,
            delivered_at = COALESCE(EXCLUDED.delivered_at, $table.delivered_at)
        """.trimIndent()
}

private object MySqlDialect : TrackingDbDialect {
    override val driverClassName = "com.mysql.cj.jdbc.Driver"

    override fun jdbcUrl(host: String, port: Int, database: String) =
        "jdbc:mysql://$host:$port/$database?useSSL=false&allowPublicKeyRetrieval=true&rewriteBatchedStatements=true"

    // MySQL has no schema below the database: tracking_database.schema is ignored.
    override fun qualified(schema: String, table: String) = "`$table`"

    override fun ensureSchema(connection: Connection, schema: String, table: String, callTable: String) {
        connection.createStatement().use { st ->
            st.execute(
                """
                CREATE TABLE IF NOT EXISTS `$table` (
                    target VARCHAR(100) NOT NULL,
                    stream VARCHAR(150) NOT NULL,
                    record_key VARCHAR(255) NOT NULL,
                    payload_hash VARCHAR(64) NOT NULL,
                    status VARCHAR(16) NOT NULL,
                    attempts INT NOT NULL DEFAULT 0,
                    http_status INT,
                    last_error TEXT,
                    receipt VARCHAR(255),
                    next_retry_at DATETIME,
                    item_json MEDIUMTEXT,
                    first_attempt_at DATETIME NOT NULL,
                    last_attempt_at DATETIME NOT NULL,
                    delivered_at DATETIME,
                    PRIMARY KEY (target, stream, record_key),
                    KEY idx_${table}_retry (status, next_retry_at),
                    KEY idx_${table}_last (target, last_attempt_at)
                ) DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
                """.trimIndent()
            )
            st.execute(
                """
                CREATE TABLE IF NOT EXISTS `$callTable` (
                    id BIGINT AUTO_INCREMENT PRIMARY KEY,
                    target VARCHAR(100) NOT NULL,
                    items INT NOT NULL,
                    success_items INT NOT NULL,
                    outcome VARCHAR(16) NOT NULL,
                    http_status INT,
                    error TEXT,
                    rejected_count INT,
                    request_body MEDIUMTEXT,
                    response_body MEDIUMTEXT,
                    duration_ms BIGINT NOT NULL,
                    called_at DATETIME NOT NULL,
                    KEY idx_${callTable}_target_at (target, called_at)
                ) DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
                """.trimIndent()
            )
        }
    }

    override fun upsertSql(table: String) =
        """
        INSERT INTO $table (target, stream, record_key, payload_hash, status, attempts, http_status, last_error, receipt,
                            next_retry_at, item_json, first_attempt_at, last_attempt_at, delivered_at)
        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
        ON DUPLICATE KEY UPDATE
            payload_hash = VALUES(payload_hash), status = VALUES(status), attempts = VALUES(attempts),
            http_status = VALUES(http_status), last_error = VALUES(last_error),
            receipt = COALESCE(VALUES(receipt), receipt), next_retry_at = VALUES(next_retry_at),
            item_json = VALUES(item_json), last_attempt_at = VALUES(last_attempt_at),
            delivered_at = COALESCE(VALUES(delivered_at), delivered_at)
        """.trimIndent()
}
