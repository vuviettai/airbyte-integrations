/*
 * Copyright (c) 2026 Airbyte, Inc., all rights reserved.
 */

package io.airbyte.integrations.destination.outboundapi

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import io.airbyte.integrations.destination.outboundapi.tracking.DbType

/**
 * Parsed connector configuration (see manifest.yaml for the user-facing spec).
 *
 * One connection = one Airbyte source (a table / view: records to deliver, or statuses to report) -> one or more
 * HTTP [Target]s. Each record is turned into an item (id, status, message, payload, all other columns as
 * attributes) and handed to every target whose routing matches it - so one stream can fan out to several systems.
 */
data class OutboundApiConfig(
    val record: RecordConfig,
    val targets: List<Target>,
    val delivery: DeliveryConfig,
    val tracking: TrackingConfig,
) {
    data class RecordConfig(
        val idField: String = "id",
        /** Optional column with the record's own status (e.g. CLEAN, GAVE_UP); empty = every record is a SUCCESS item. */
        val statusField: String? = null,
        /** Raw values of [statusField] that mean SUCCESS (case-insensitive); anything else is FAILED. */
        val successValues: List<String> = listOf("SUCCESS", "CLEAN", "OK", "1", "TRUE"),
        val messageField: String? = null,
        /** Column holding a ready-made payload (JSON or XML text) - optional when the body is built by template. */
        val payloadField: String? = "payload",
        /** Optional column whose value picks the target(s), matched against [Target.routeValues]. */
        val routeField: String? = null,
        /** Columns left out of the change hash (e.g. an extraction timestamp that changes on every read). */
        val hashExcludeFields: Set<String> = emptySet(),
    )

    enum class Mode { BATCH, GROUP_BY_STATUS, SINGLE }

    enum class BodyType { JSON, TEXT }

    enum class AuthType { NONE, BEARER, LOGIN }

    enum class OnFailure { RETRY, REJECTED }

    data class Auth(
        val type: AuthType = AuthType.NONE,
        val token: String? = null,
        val header: String = "Authorization",
        val prefix: String = "Bearer ",
        val loginUrl: String? = null,
        val loginBody: String? = null,
        val tokenPath: String = "accessToken",
        val expiresInPath: String? = "expiresIn",
        val tokenTtlSeconds: Long = 3000,
    )

    data class Target(
        val name: String,
        val url: String,
        val method: String = "POST",
        val contentType: String = "application/json",
        val headers: Map<String, String> = emptyMap(),
        val auth: Auth = Auth(),
        /** Streams this target takes (empty = every stream). */
        val streams: Set<String> = emptySet(),
        /** Values of record.route_field this target takes (empty = any value). */
        val routeValues: Set<String> = emptySet(),
        val mode: Mode = Mode.BATCH,
        val maxItems: Int = 100,
        val bodyType: BodyType = BodyType.JSON,
        val body: String,
        val item: String? = null,
        val itemSuccess: String? = null,
        val itemFailed: String? = null,
        val statusSuccessValue: String = "SUCCESS",
        val statusFailedValue: String = "FAILED",
        /** Dot path in the JSON response that must hold one of [successValues]; empty = HTTP 2xx is enough. */
        val successPath: String? = null,
        val successValues: List<String> = listOf("true"),
        /** Dot path of a "not updated" counter (ATTP failedCount): logged, does not fail the request. */
        val rejectedCountPath: String? = null,
        /** Dot path of a receipt id kept per item (e.g. MaTiepNhan). */
        val receiptPath: String? = null,
        /** HTTP statuses answered with a retry (the rest of non-2xx is REJECTED). */
        val retryOnHttp: Set<Int> = parseStatuses("408,425,429,500-599"),
        /** 2xx whose success-path says no: retry (default, bounded by max attempts) or reject at once. */
        val onBusinessFailure: OnFailure = OnFailure.RETRY,
        val timeoutSeconds: Long = 30,
        val insecureTls: Boolean = false,
        val maxInFlight: Int = 4,
    ) {
        fun takes(stream: String, routeValue: String?): Boolean =
            (streams.isEmpty() || streams.any { it.equals(stream, ignoreCase = true) || stream.endsWith(".$it") }) &&
                (routeValues.isEmpty() || (routeValue != null && routeValues.any { it.equals(routeValue, ignoreCase = true) }))
    }

    data class DeliveryConfig(
        /** Records buffered per batch; a batch is sent and recorded before Airbyte checkpoints it. */
        val batchRecords: Int = 500,
        val maxAttempts: Int = 6,
        val retryBaseSeconds: Long = 60,
        val retryMaxSeconds: Long = 3600,
        /** Due retries re-sent at the start of each sync (0 = none). */
        val retryPassLimit: Int = 2000,
        /** Skip an item already SUCCESS / REJECTED / GAVE_UP / waiting to retry with the same content. */
        val dedupe: Boolean = true,
        /** Keep request bodies in the call log (they may hold personal data - off by default). */
        val logRequestBodies: Boolean = false,
    )

    data class TrackingConfig(
        val dbType: DbType,
        val host: String,
        val port: Int,
        val database: String,
        val schema: String,
        val table: String,
        val username: String,
        val password: String,
    ) {
        val callTable: String get() = "${table}_call"
    }

    companion object {
        private val mapper = ObjectMapper()

        fun parseStatuses(text: String?): Set<Int> {
            if (text.isNullOrBlank()) return emptySet()
            return text.split(',').map { it.trim() }.filter { it.isNotEmpty() }.flatMap { part ->
                if (part.contains('-')) {
                    val (a, b) = part.split('-').map { it.trim().toInt() }
                    (a..b).toList()
                } else listOf(part.toInt())
            }.toSet()
        }

        private fun JsonNode?.str(field: String): String? =
            this?.get(field)?.takeUnless { it.isNull }?.asText()?.takeUnless { it.isBlank() }

        private fun JsonNode?.req(field: String, where: String): String =
            str(field) ?: throw IllegalArgumentException("Missing required field '$where.$field'")

        private fun JsonNode?.list(field: String): List<String> {
            val node = this?.get(field) ?: return emptyList()
            return when {
                node.isArray -> node.mapNotNull { it.asText().trim().takeIf { s -> s.isNotEmpty() } }
                node.isTextual -> node.asText().split(',').map { it.trim() }.filter { it.isNotEmpty() }
                else -> emptyList()
            }
        }

        private fun JsonNode?.int(field: String, default: Int) = this?.get(field)?.takeIf { it.canConvertToInt() }?.asInt() ?: default

        private fun JsonNode?.long(field: String, default: Long) = this?.get(field)?.takeIf { it.canConvertToLong() }?.asLong() ?: default

        private fun JsonNode?.bool(field: String, default: Boolean) = this?.get(field)?.takeIf { it.isBoolean }?.asBoolean() ?: default

        /** Headers as a JSON object, or a JSON object written as text (easier to type in the Airbyte UI). */
        private fun headers(node: JsonNode?): Map<String, String> {
            val value = node ?: return emptyMap()
            val obj = if (value.isTextual) value.asText().takeIf { it.isNotBlank() }?.let { mapper.readTree(it) } else value
            return obj?.fields()?.asSequence()?.associate { it.key to it.value.asText() } ?: emptyMap()
        }

        fun from(config: JsonNode): OutboundApiConfig {
            val r = config.get("record")
            val record =
                RecordConfig(
                    idField = r.str("id_field") ?: "id",
                    statusField = r.str("status_field"),
                    successValues = r.list("success_values").ifEmpty { RecordConfig().successValues },
                    messageField = r.str("message_field"),
                    payloadField = r.str("payload_field"),
                    routeField = r.str("route_field"),
                    hashExcludeFields = r.list("hash_exclude_fields").toSet(),
                )
            val targetsNode =
                config.get("targets")?.takeIf { it.isArray && it.size() > 0 }
                    ?: throw IllegalArgumentException("At least one target is required ('targets')")
            val targets =
                targetsNode.mapIndexed { i, t ->
                    val where = "targets[$i]"
                    val a = t.get("auth")
                    val auth =
                        Auth(
                            type = AuthType.valueOf((a.str("type") ?: "NONE").uppercase()),
                            token = a.str("token"),
                            header = a.str("header") ?: "Authorization",
                            prefix = a?.get("prefix")?.asText() ?: "Bearer ",
                            loginUrl = a.str("login_url"),
                            loginBody = a.str("login_body"),
                            tokenPath = a.str("token_path") ?: "accessToken",
                            expiresInPath = a.str("expires_in_path") ?: "expiresIn",
                            tokenTtlSeconds = a.long("token_ttl_seconds", 3000),
                        )
                    if (auth.type == AuthType.BEARER) requireNotNull(auth.token) { "$where.auth.token is required for BEARER" }
                    if (auth.type == AuthType.LOGIN) requireNotNull(auth.loginUrl) { "$where.auth.login_url is required for LOGIN" }
                    Target(
                        name = t.req("name", where),
                        url = t.req("url", where),
                        method = (t.str("method") ?: "POST").uppercase(),
                        contentType = t.str("content_type") ?: "application/json",
                        headers = headers(t.get("headers")),
                        auth = auth,
                        streams = t.list("streams").toSet(),
                        routeValues = t.list("route_values").toSet(),
                        mode = Mode.valueOf((t.str("mode") ?: "BATCH").uppercase()),
                        maxItems = t.int("max_items", 100).coerceAtLeast(1),
                        bodyType = BodyType.valueOf((t.str("body_type") ?: "JSON").uppercase()),
                        body = t.req("body", where),
                        item = t.str("item"),
                        itemSuccess = t.str("item_success"),
                        itemFailed = t.str("item_failed"),
                        statusSuccessValue = t.str("status_success_value") ?: "SUCCESS",
                        statusFailedValue = t.str("status_failed_value") ?: "FAILED",
                        successPath = t.str("success_path"),
                        successValues = t.list("success_values").ifEmpty { listOf("true") },
                        rejectedCountPath = t.str("rejected_count_path"),
                        receiptPath = t.str("receipt_path"),
                        retryOnHttp = t.str("retry_on_http")?.let { parseStatuses(it) } ?: parseStatuses("408,425,429,500-599"),
                        onBusinessFailure = OnFailure.valueOf((t.str("on_business_failure") ?: "RETRY").uppercase()),
                        timeoutSeconds = t.long("timeout_seconds", 30),
                        insecureTls = t.bool("insecure_tls", false),
                        maxInFlight = t.int("max_in_flight", 4).coerceIn(1, 64),
                    ).also {
                        require(it.bodyType == BodyType.JSON || it.mode == Mode.SINGLE) {
                            "$where: body_type TEXT sends one item per request - set mode SINGLE"
                        }
                    }
                }
            val names = targets.groupBy { it.name }.filter { it.value.size > 1 }.keys
            require(names.isEmpty()) { "Target names must be unique: $names" }
            val d = config.get("delivery")
            val delivery =
                DeliveryConfig(
                    batchRecords = d.int("batch_records", 500).coerceIn(1, 100_000),
                    maxAttempts = d.int("max_attempts", 6).coerceAtLeast(1),
                    retryBaseSeconds = d.long("retry_base_seconds", 60).coerceAtLeast(1),
                    retryMaxSeconds = d.long("retry_max_seconds", 3600).coerceAtLeast(1),
                    retryPassLimit = d.int("retry_pass_limit", 2000).coerceAtLeast(0),
                    dedupe = d.bool("dedupe", true),
                    logRequestBodies = d.bool("log_request_bodies", false),
                )
            val db =
                config.get("tracking_database")
                    ?: throw IllegalArgumentException("Missing required 'tracking_database' configuration block")
            val dbType = DbType.valueOf((db.str("db_type") ?: "POSTGRES").uppercase())
            val tracking =
                TrackingConfig(
                    dbType = dbType,
                    host = db.req("host", "tracking_database"),
                    port = db.int("port", if (dbType == DbType.MYSQL) 3306 else 5432),
                    database = db.req("database", "tracking_database"),
                    schema = db.str("schema") ?: "public",
                    table = db.str("table") ?: "outbound_delivery",
                    username = db.req("username", "tracking_database"),
                    password = db.req("password", "tracking_database"),
                )
            return OutboundApiConfig(record, targets, delivery, tracking)
        }
    }
}
