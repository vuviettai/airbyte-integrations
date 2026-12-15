/*
 * Copyright (c) 2026 Airbyte, Inc., all rights reserved.
 */

package io.airbyte.integrations.destination.outboundapi.template

import com.fasterxml.jackson.databind.ObjectMapper
import kotlin.test.assertEquals
import kotlin.test.assertNull
import org.junit.jupiter.api.Test

class TemplateTest {
    private val mapper = ObjectMapper()
    private val template = Template(mapper)

    private fun render(tpl: String, values: Map<String, Any?>) =
        mapper.writeValueAsString(template.renderJson(template.parseJson(tpl, "t"), { values[it] }))

    @Test
    fun `whole placeholder becomes a typed value`() {
        val ids = mapper.readTree("""["a","b"]""")
        assertEquals(
            """{"ids":["a","b"],"n":12,"s":"12","j":{"x":1},"missing":null,"nested":[{"k":"a"}]}""",
            render(
                """{"ids": "{{ids}}", "n": "{{ n | number }}", "s": "{{n|string}}", "j": "{{raw|json}}", "missing": "{{nope}}", "nested": [{"k": "{{first}}"}]}""",
                mapOf("ids" to ids, "n" to "12", "raw" to """{"x":1}""", "first" to "a"),
            ),
        )
    }

    @Test
    fun `inline placeholders are substituted as text`() {
        assertEquals("""{"m":"Lỗi: sai mã (3)"}""", render("""{"m": "Lỗi: {{message}} ({{count}})"}""", mapOf("message" to "sai mã", "count" to 3)))
        assertEquals("<x>abc</x>", template.renderText("<x>{{payload}}</x>", { if (it == "payload") "abc" else null }))
    }

    @Test
    fun `at matches keys case-insensitively by dot path`() {
        val root = mapper.readTree("""{"Data": {"MaTiepNhan": "R1"}, "succeeded": true}""")
        assertEquals("R1", Template.at(root, "data.maTiepNhan")?.asText())
        assertEquals(true, Template.at(root, "Succeeded")?.asBoolean())
        assertNull(Template.at(root, "data.x.y"))
    }
}
