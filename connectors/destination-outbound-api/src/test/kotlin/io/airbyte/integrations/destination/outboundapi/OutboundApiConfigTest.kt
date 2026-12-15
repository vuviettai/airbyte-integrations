/*
 * Copyright (c) 2026 Airbyte, Inc., all rights reserved.
 */

package io.airbyte.integrations.destination.outboundapi

import io.airbyte.cdk.util.Jsons
import io.airbyte.integrations.destination.outboundapi.OutboundApiConfig.AuthType
import io.airbyte.integrations.destination.outboundapi.OutboundApiConfig.Mode
import io.airbyte.integrations.destination.outboundapi.tracking.DbType
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test

class OutboundApiConfigTest {

    private val db = """"tracking_database": {"host": "localhost", "database": "postgres", "username": "u", "password": "p"}"""

    @Test
    fun `parses minimal config with defaults`() {
        val c = OutboundApiConfig.from(Jsons.readTree("""{"targets": [{"name": "t", "url": "http://x/y", "body": "{\"ids\": \"{{ids}}\"}"}], $db}"""))
        assertEquals("id", c.record.idField)
        assertNull(c.record.statusField)
        val t = c.targets.single()
        assertEquals(Mode.BATCH, t.mode)
        assertEquals(100, t.maxItems)
        assertEquals(AuthType.NONE, t.auth.type)
        assertTrue(503 in t.retryOnHttp && 429 in t.retryOnHttp && 400 !in t.retryOnHttp)
        assertEquals(500, c.delivery.batchRecords)
        assertEquals(DbType.POSTGRES, c.tracking.dbType)
        assertEquals(5432, c.tracking.port)
        assertEquals("outbound_delivery", c.tracking.table)
        assertEquals("outbound_delivery_call", c.tracking.callTable)
    }

    @Test
    fun `parses full target and lists given as text`() {
        val c =
            OutboundApiConfig.from(
                Jsons.readTree(
                    """
                    {"record": {"id_field": "ma", "status_field": "kq", "success_values": "CLEAN, ok", "route_field": "nguon"},
                     "targets": [{"name": "cbccvc", "url": "http://x", "mode": "group_by_status", "max_items": 50,
                       "headers": "{\"X-Key\": \"k\"}", "streams": "a, b", "route_values": ["CBCCVC"],
                       "auth": {"type": "LOGIN", "login_url": "http://x/login", "prefix": ""},
                       "body": "{}", "success_path": "Succeeded", "retry_on_http": "500,502-504",
                       "on_business_failure": "REJECTED"}],
                     "delivery": {"max_attempts": 3}, $db}
                    """
                )
            )
        assertEquals(listOf("CLEAN", "ok"), c.record.successValues)
        val t = c.targets.single()
        assertEquals(Mode.GROUP_BY_STATUS, t.mode)
        assertEquals(mapOf("X-Key" to "k"), t.headers)
        assertEquals("", t.auth.prefix)
        assertEquals(setOf(500, 502, 503, 504), t.retryOnHttp)
        assertEquals(OutboundApiConfig.OnFailure.REJECTED, t.onBusinessFailure)
        assertEquals(3, c.delivery.maxAttempts)
        assertTrue(t.takes("a", "cbccvc"))
        assertTrue(t.takes("public.b", "CBCCVC"))
        assertFalse(t.takes("a", "NKT"))
        assertFalse(t.takes("c", "CBCCVC"))
        assertFalse(t.takes("a", null))
    }

    @Test
    fun `rejects invalid configs`() {
        fun parse(targets: String) = OutboundApiConfig.from(Jsons.readTree("""{"targets": $targets, $db}"""))
        assertFailsWith<IllegalArgumentException> { parse("[]") }
        assertFailsWith<IllegalArgumentException> { parse("""[{"name": "t", "url": "http://x"}]""") }
        assertFailsWith<IllegalArgumentException> {
            parse("""[{"name": "t", "url": "http://x", "body": "{}"}, {"name": "t", "url": "http://y", "body": "{}"}]""")
        }
        assertFailsWith<IllegalArgumentException> { parse("""[{"name": "t", "url": "http://x", "body": "x", "body_type": "TEXT"}]""") }
        assertFailsWith<IllegalArgumentException> { parse("""[{"name": "t", "url": "http://x", "body": "{}", "auth": {"type": "BEARER"}}]""") }
        assertFailsWith<IllegalArgumentException> { OutboundApiConfig.from(Jsons.readTree("""{"targets": [{"name": "t", "url": "u", "body": "{}"}]}""")) }
    }
}
