/*
 * Copyright (c) 2026 Airbyte, Inc., all rights reserved.
 */

package io.airbyte.integrations.destination.outboundapi.delivery

import com.fasterxml.jackson.databind.ObjectMapper
import io.airbyte.integrations.destination.outboundapi.OutboundApiConfig.RecordConfig
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import org.junit.jupiter.api.Test

class RecordMapperTest {
    private val mapper = ObjectMapper()
    private val rm =
        RecordMapper(
            RecordConfig(idField = "ma", statusField = "kq", messageField = "loi", payloadField = null, routeField = "nguon", hashExcludeFields = setOf("extracted_at")),
            mapper,
        )

    private fun item(json: String) = rm.toItem("s", mapper.readTree(json))

    @Test
    fun `maps id status message route`() {
        val ok = item("""{"ma": 7, "kq": "clean", "nguon": "NKT"}""")
        assertEquals("7", ok.id)
        assertEquals(Item.SUCCESS, ok.status)
        assertEquals("NKT", ok.routeValue)
        val bad = item("""{"ma": "8", "kq": "GAVE_UP", "loi": "sai CCCD"}""")
        assertEquals(Item.FAILED, bad.status)
        assertEquals("sai CCCD", bad.message)
        assertEquals(Item.FAILED, item("""{"ma": "9"}""").status)
    }

    @Test
    fun `hash ignores excluded and airbyte columns but sees changes`() {
        val a = item("""{"ma": "1", "kq": "CLEAN", "x": 1, "extracted_at": "t1", "_airbyte_raw_id": "r1"}""")
        val b = item("""{"_airbyte_raw_id": "r2", "extracted_at": "t2", "x": 1, "kq": "CLEAN", "ma": "1"}""")
        assertEquals(a.hash, b.hash)
        assertNotEquals(a.hash, item("""{"ma": "1", "kq": "CLEAN", "x": 2}""").hash)
        assertNotEquals(a.hash, item("""{"ma": "1", "kq": "FAILED", "x": 1}""").hash)
    }

    @Test
    fun `item round-trips through json and requires an id`() {
        val a = item("""{"ma": "1", "kq": "CLEAN", "nested": {"a": [1, 2]}}""")
        assertEquals(a, Item.fromJson(mapper, a.toJson(mapper)))
        assertFailsWith<IllegalArgumentException> { item("""{"ma": " "}""") }
    }
}
