/*
 * Copyright (c) 2026 Airbyte, Inc., all rights reserved.
 */

package io.airbyte.integrations.destination.outboundapi.delivery

import com.fasterxml.jackson.databind.ObjectMapper
import io.airbyte.cdk.util.Jsons
import io.airbyte.integrations.destination.outboundapi.OutboundApiConfig
import io.airbyte.integrations.destination.outboundapi.OutboundApiConfig.RecordConfig
import io.airbyte.integrations.destination.outboundapi.stats.SyncStats
import io.airbyte.integrations.destination.outboundapi.tracking.DeliveryRow
import io.airbyte.integrations.destination.outboundapi.tracking.DeliveryStatus
import io.airbyte.integrations.destination.outboundapi.tracking.RetryRow
import io.airbyte.integrations.destination.outboundapi.tracking.TrackedState
import io.airbyte.integrations.destination.outboundapi.tracking.TrackingRepository
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import java.time.LocalDateTime
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import org.junit.jupiter.api.Test

class DeliveryEngineTest {
    private val mapper = ObjectMapper()
    private val now = LocalDateTime.of(2026, 12, 15, 10, 0)
    private val config =
        OutboundApiConfig.from(
            Jsons.readTree(
                """
                {"record": {"route_field": "src"},
                 "targets": [{"name": "a", "url": "http://a", "body": "{}", "route_values": ["A"]},
                             {"name": "both", "url": "http://b", "body": "{}"}],
                 "delivery": {"max_attempts": 3, "retry_base_seconds": 60, "retry_max_seconds": 200},
                 "tracking_database": {"host": "h", "database": "d", "username": "u", "password": "p"}}
                """
            )
        )
    private val rm = RecordMapper(config.record, mapper)
    private fun item(id: String, src: String) = rm.toItem("s", mapper.readTree("""{"id": "$id", "src": "$src"}"""))

    private val tracking = mockk<TrackingRepository>(relaxed = true)
    private val client = mockk<TargetClient>()
    private val stats = SyncStats()
    private val engine = DeliveryEngine(config, tracking, client, stats, mapper) { now }

    private fun answer(outcome: Outcome) {
        every { client.send(any(), any()) } answers {
            listOf(RequestResult(firstArg<OutboundApiConfig.Target>().name, secondArg(), outcome, 200, null, null, null, "{}", "{}", 1))
        }
    }

    @Test
    fun `fans out by route and dedupes unchanged items`() {
        val i1 = item("1", "A")
        val i2 = item("2", "B")
        every { tracking.lookup("a", any()) } returns emptyMap()
        every { tracking.lookup("both", any()) } returns mapOf(("s" to "1") to TrackedState(DeliveryStatus.SUCCESS, i1.hash, 1))
        answer(Outcome.SUCCESS)
        engine.deliver(listOf(i1, i2))
        verify { client.send(match { it.name == "a" }, listOf(i1)) }
        verify { client.send(match { it.name == "both" }, listOf(i2)) }
        assertEquals(1, stats.get("both.unchanged_skipped"))
        assertEquals(1, stats.get("a.success"))
        assertEquals(1, stats.get("both.success"))
    }

    @Test
    fun `retry keeps the item with backoff, retry pass gives up at max attempts`() {
        every { tracking.lookup(any(), any()) } returns emptyMap()
        answer(Outcome.RETRY)
        val rows = slot<List<DeliveryRow>>()
        every { tracking.record(capture(rows)) } returns Unit
        engine.deliver(listOf(item("1", "B")))
        val row = rows.captured.single()
        assertEquals(DeliveryStatus.RETRY, row.status)
        assertEquals(1, row.attempts)
        assertEquals(now.plusSeconds(60), row.nextRetryAt)
        assertNotNull(row.itemJson)

        every { tracking.dueRetries(now, any()) } returns listOf(RetryRow("both", "s", "1", 2, row.itemJson))
        engine.retryPass()
        val last = rows.captured.single()
        assertEquals(DeliveryStatus.GAVE_UP, last.status)
        assertEquals(3, last.attempts)
        assertNull(last.nextRetryAt)
        assertNotNull(last.itemJson)
        assertEquals(listOf(60L, 120L, 200L, 200L), (1..4).map { engine.backoff(it) })
    }

    @Test
    fun `retry rows of a removed target are given up`() {
        every { tracking.dueRetries(now, any()) } returns listOf(RetryRow("gone", "s", "1", 1, item("1", "A").toJson(mapper)))
        engine.retryPass()
        verify { tracking.giveUp("gone", listOf("s" to "1"), any(), now) }
        verify(exactly = 0) { client.send(any(), any()) }
    }
}
