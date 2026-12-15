/*
 * Copyright (c) 2026 Airbyte, Inc., all rights reserved.
 */

package io.airbyte.integrations.destination.outboundapi.tracking

import io.airbyte.integrations.destination.outboundapi.OutboundApiConfig
import io.airbyte.integrations.destination.outboundapi.delivery.RequestResult
import io.github.oshai.kotlinlogging.KotlinLogging
import java.sql.Timestamp
import java.sql.Types
import java.time.LocalDateTime
import javax.sql.DataSource

private val logger = KotlinLogging.logger {}

/** The connector's own state: per-item outcome (dedupe + retry queue) and the call log. */
class TrackingRepository(private val dataSource: DataSource, private val config: OutboundApiConfig.TrackingConfig) {

    private val dialect = TrackingDbDialect.forType(config.dbType)
    private val table = dialect.qualified(config.schema, config.table)
    private val callTable = dialect.qualified(config.schema, config.callTable)

    fun ensureSchema() {
        dataSource.connection.use { dialect.ensureSchema(it, config.schema, config.table, config.callTable) }
        logger.info { "Tracking tables ready: $table, $callTable (${config.dbType})" }
    }

    /** Known state of these (stream, record_key) for one target. */
    fun lookup(target: String, keys: List<Pair<String, String>>): Map<Pair<String, String>, TrackedState> {
        val result = HashMap<Pair<String, String>, TrackedState>()
        keys.distinct().groupBy({ it.first }, { it.second }).forEach { (stream, ids) ->
            ids.chunked(500).forEach { chunk ->
                val marks = chunk.joinToString(",") { "?" }
                dataSource.connection.use { conn ->
                    conn.prepareStatement(
                        "SELECT record_key, status, payload_hash, attempts FROM $table WHERE target = ? AND stream = ? AND record_key IN ($marks)"
                    ).use { st ->
                        st.setString(1, target)
                        st.setString(2, stream)
                        chunk.forEachIndexed { i, id -> st.setString(3 + i, id) }
                        st.executeQuery().use { rs ->
                            while (rs.next()) {
                                result[stream to rs.getString(1)] =
                                    TrackedState(DeliveryStatus.valueOf(rs.getString(2)), rs.getString(3), rs.getInt(4))
                            }
                        }
                    }
                }
            }
        }
        return result
    }

    fun record(rows: List<DeliveryRow>) {
        if (rows.isEmpty()) return
        dataSource.connection.use { conn ->
            conn.autoCommit = false
            try {
                conn.prepareStatement(dialect.upsertSql(table)).use { st ->
                    rows.forEach { r ->
                        st.setString(1, r.target)
                        st.setString(2, r.stream.take(150))
                        st.setString(3, r.recordKey.take(255))
                        st.setString(4, r.hash)
                        st.setString(5, r.status.name)
                        st.setInt(6, r.attempts)
                        if (r.httpStatus == null) st.setNull(7, Types.INTEGER) else st.setInt(7, r.httpStatus)
                        st.setString(8, r.error)
                        st.setString(9, r.receipt?.take(255))
                        st.setTimestamp(10, r.nextRetryAt?.let { Timestamp.valueOf(it) })
                        st.setString(11, r.itemJson)
                        st.setTimestamp(12, Timestamp.valueOf(r.at))
                        st.setTimestamp(13, Timestamp.valueOf(r.at))
                        st.setTimestamp(14, if (r.status == DeliveryStatus.SUCCESS) Timestamp.valueOf(r.at) else null)
                        st.addBatch()
                    }
                    st.executeBatch()
                }
                conn.commit()
            } catch (e: Exception) {
                conn.rollback()
                throw e
            } finally {
                conn.autoCommit = true
            }
        }
    }

    fun dueRetries(now: LocalDateTime, limit: Int): List<RetryRow> =
        dataSource.connection.use { conn ->
            conn.prepareStatement(
                "SELECT target, stream, record_key, attempts, item_json FROM $table " +
                    "WHERE status = 'RETRY' AND next_retry_at <= ? ORDER BY next_retry_at"
            ).use { st ->
                st.setTimestamp(1, Timestamp.valueOf(now))
                st.maxRows = limit
                st.executeQuery().use { rs ->
                    val rows = ArrayList<RetryRow>()
                    while (rs.next()) rows.add(RetryRow(rs.getString(1), rs.getString(2), rs.getString(3), rs.getInt(4), rs.getString(5)))
                    rows
                }
            }
        }

    fun giveUp(target: String, keys: List<Pair<String, String>>, error: String, now: LocalDateTime) {
        dataSource.connection.use { conn ->
            conn.prepareStatement(
                "UPDATE $table SET status = 'GAVE_UP', last_error = ?, next_retry_at = NULL, item_json = NULL, last_attempt_at = ? " +
                    "WHERE target = ? AND stream = ? AND record_key = ?"
            ).use { st ->
                keys.forEach { (stream, key) ->
                    st.setString(1, error)
                    st.setTimestamp(2, Timestamp.valueOf(now))
                    st.setString(3, target)
                    st.setString(4, stream)
                    st.setString(5, key)
                    st.addBatch()
                }
                st.executeBatch()
            }
        }
    }

    /** Never throws: a broken call log must not fail delivery. */
    fun logCalls(results: List<RequestResult>, now: LocalDateTime, withRequestBodies: Boolean) {
        if (results.isEmpty()) return
        try {
            dataSource.connection.use { conn ->
                conn.prepareStatement(
                    "INSERT INTO $callTable (target, items, success_items, outcome, http_status, error, rejected_count, " +
                        "request_body, response_body, duration_ms, called_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)"
                ).use { st ->
                    results.forEach { r ->
                        st.setString(1, r.target)
                        st.setInt(2, r.items.size)
                        st.setInt(3, r.items.count { it.success })
                        st.setString(4, r.outcome.name)
                        if (r.httpStatus == null) st.setNull(5, Types.INTEGER) else st.setInt(5, r.httpStatus)
                        st.setString(6, r.error?.take(2000))
                        if (r.rejectedCount == null) st.setNull(7, Types.INTEGER) else st.setInt(7, r.rejectedCount)
                        st.setString(8, if (withRequestBodies) r.requestBody.take(20000) else null)
                        st.setString(9, r.responseBody?.take(4000))
                        st.setLong(10, r.durationMs)
                        st.setTimestamp(11, Timestamp.valueOf(now))
                        st.addBatch()
                    }
                    st.executeBatch()
                }
            }
        } catch (e: Exception) {
            logger.warn { "call log not written: ${e.message}" }
        }
    }
}
