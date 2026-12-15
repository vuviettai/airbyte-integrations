/*
 * Copyright (c) 2026 Airbyte, Inc., all rights reserved.
 */

package io.airbyte.integrations.destination.outboundapi.delivery

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.node.JsonNodeFactory
import com.fasterxml.jackson.databind.node.ObjectNode
import io.airbyte.integrations.destination.outboundapi.OutboundApiConfig.RecordConfig
import java.security.MessageDigest
import java.util.TreeMap

/**
 * One thing to deliver: a record to push, or a status to report.
 *
 * @param attrs every column of the record (templates read them by name)
 * @param hash  sha256 of status + message + payload + attrs (minus record.hash_exclude_fields and _airbyte*):
 *              an unchanged record is not sent again, a changed one (new status, fixed data) is.
 */
data class Item(
    val stream: String,
    val id: String,
    val status: String,
    val message: String?,
    val payload: JsonNode?,
    val attrs: ObjectNode,
    val routeValue: String?,
    val hash: String,
) {
    val success: Boolean get() = status == SUCCESS

    fun toJson(mapper: ObjectMapper): String {
        val node = JsonNodeFactory.instance.objectNode()
        node.put("stream", stream).put("id", id).put("status", status).put("message", message)
        node.set<JsonNode>("payload", payload)
        node.set<JsonNode>("attrs", attrs)
        node.put("routeValue", routeValue).put("hash", hash)
        return mapper.writeValueAsString(node)
    }

    companion object {
        const val SUCCESS = "SUCCESS"
        const val FAILED = "FAILED"

        fun fromJson(mapper: ObjectMapper, json: String): Item {
            val n = mapper.readTree(json)
            fun s(f: String) = n.get(f)?.takeUnless { it.isNull }?.asText()
            return Item(
                stream = s("stream")!!,
                id = s("id")!!,
                status = s("status")!!,
                message = s("message"),
                payload = n.get("payload")?.takeUnless { it.isNull },
                attrs = (n.get("attrs") as? ObjectNode) ?: JsonNodeFactory.instance.objectNode(),
                routeValue = s("routeValue"),
                hash = s("hash")!!,
            )
        }
    }
}

/** Record (columns of the Airbyte stream) -> [Item], following the `record` block of the config. */
class RecordMapper(private val config: RecordConfig, private val mapper: ObjectMapper) {

    private val successValues = config.successValues.map { it.uppercase() }.toSet()

    fun toItem(stream: String, record: JsonNode): Item {
        val id =
            record.get(config.idField)?.takeUnless { it.isNull }?.asText()?.trim()?.takeIf { it.isNotEmpty() }
                ?: throw IllegalArgumentException(
                    "Record on stream $stream has no value in '${config.idField}' (record.id_field) - every record " +
                        "needs the id its target knows it by."
                )
        val status =
            config.statusField?.let { field ->
                val raw = record.get(field)?.takeUnless { it.isNull }?.asText()?.trim()?.uppercase()
                if (raw != null && raw in successValues) Item.SUCCESS else Item.FAILED
            } ?: Item.SUCCESS
        val message = config.messageField?.let { record.get(it)?.takeUnless { n -> n.isNull }?.asText() }
        val payload = config.payloadField?.let { record.get(it)?.takeUnless { n -> n.isNull } }
        val attrs = (record as? ObjectNode)?.deepCopy() ?: JsonNodeFactory.instance.objectNode()
        val route = config.routeField?.let { record.get(it)?.takeUnless { n -> n.isNull }?.asText() }
        return Item(stream, id, status, message, payload, attrs, route, hash(status, message, payload, attrs))
    }

    private fun hash(status: String, message: String?, payload: JsonNode?, attrs: ObjectNode): String {
        val canonical = TreeMap<String, Any?>()
        attrs.fields().forEach { (k, v) ->
            if (!k.startsWith("_airbyte") && k !in config.hashExcludeFields) canonical[k] = v
        }
        val text = mapper.writeValueAsString(listOf(status, message, payload, canonical))
        return MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
    }
}
