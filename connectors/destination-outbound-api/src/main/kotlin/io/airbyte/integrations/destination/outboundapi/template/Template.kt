/*
 * Copyright (c) 2026 Airbyte, Inc., all rights reserved.
 */

package io.airbyte.integrations.destination.outboundapi.template

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.node.ArrayNode
import com.fasterxml.jackson.databind.node.JsonNodeFactory
import com.fasterxml.jackson.databind.node.ObjectNode
import com.fasterxml.jackson.databind.node.TextNode
import java.math.BigDecimal

/**
 * Tiny JSON-in / JSON-out templating for request bodies, so a target is described by configuration only.
 *
 * In a JSON template, a string that is exactly one placeholder is REPLACED by a typed value:
 * `"{{items}}"` -> array of the request's items rendered with the item template, `"{{x|number}}"` -> number,
 * `"{{x|json}}"` -> parsed JSON, `"{{x|string}}"` -> text. A missing value becomes `null`. Placeholders inside a
 * longer string are substituted as text (`"Lỗi: {{message}}"`). Object keys are not templated.
 *
 * In a TEXT template (XML, raw passthrough) every placeholder is substituted as text: `{{payload}}` sends the
 * record's payload unchanged.
 */
class Template(private val mapper: ObjectMapper) {

    fun parseJson(template: String, what: String): JsonNode {
        require(template.isNotBlank()) { "$what template is empty" }
        return try {
            mapper.readTree(template)
        } catch (e: Exception) {
            throw IllegalArgumentException("$what template is not valid JSON: ${e.message}", e)
        }
    }

    fun renderJson(node: JsonNode, lookup: (String) -> Any?): JsonNode =
        when {
            node.isTextual -> renderString(node.asText(), lookup)
            node.isObject -> {
                val out = JsonNodeFactory.instance.objectNode()
                node.fields().forEach { (k, v) -> out.set<JsonNode>(k, renderJson(v, lookup)) }
                out
            }
            node.isArray -> {
                val out = JsonNodeFactory.instance.arrayNode()
                node.forEach { out.add(renderJson(it, lookup)) }
                out
            }
            else -> node.deepCopy()
        }

    fun renderText(text: String, lookup: (String) -> Any?): String =
        INLINE.replace(text) { m -> asText(lookup(m.groupValues[1])) }

    private fun renderString(text: String, lookup: (String) -> Any?): JsonNode {
        val whole = WHOLE.matchEntire(text.trim())
        if (whole != null) {
            return typed(lookup(whole.groupValues[1]), whole.groupValues[2].ifBlank { null })
        }
        return TextNode.valueOf(renderText(text, lookup))
    }

    private fun typed(value: Any?, type: String?): JsonNode {
        if (value == null) return JsonNodeFactory.instance.nullNode()
        return when (type) {
            "string" -> TextNode.valueOf(asText(value))
            "number" -> {
                val text = asText(value).trim()
                try {
                    if (text.contains('.')) JsonNodeFactory.instance.numberNode(BigDecimal(text))
                    else JsonNodeFactory.instance.numberNode(text.toLong())
                } catch (e: NumberFormatException) {
                    throw IllegalArgumentException("'$text' is not a number")
                }
            }
            "json" ->
                if (value is JsonNode && !value.isTextual) value
                else mapper.readTree(asText(value))
            else -> if (value is JsonNode) value else mapper.valueToTree(value)
        }
    }

    private fun asText(value: Any?): String =
        when (value) {
            null -> ""
            is JsonNode -> if (value.isValueNode) value.asText() else value.toString()
            else -> value.toString()
        }

    companion object {
        private val WHOLE = Regex("""^\{\{\s*([A-Za-z0-9_.\-]+)\s*(?:\|\s*(number|string|json)\s*)?}}$""")
        private val INLINE = Regex("""\{\{\s*([A-Za-z0-9_.\-]+)\s*}}""")

        /** Value at a dot path, keys matched case-insensitively ("Succeeded" finds "succeeded"). */
        fun at(root: JsonNode?, path: String): JsonNode? {
            var node = root
            for (part in path.split('.')) {
                if (node == null || !node.isObject) return null
                node = node.get(part)
                    ?: node.fields().asSequence().firstOrNull { it.key.equals(part, ignoreCase = true) }?.value
            }
            return node
        }

        fun emptyArray(): ArrayNode = JsonNodeFactory.instance.arrayNode()

        fun emptyObject(): ObjectNode = JsonNodeFactory.instance.objectNode()
    }
}
