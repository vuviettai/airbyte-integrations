/*
 * Copyright (c) 2026 Airbyte, Inc., all rights reserved.
 */

package io.airbyte.integrations.destination.outboundapi.delivery

import com.fasterxml.jackson.databind.ObjectMapper
import io.airbyte.integrations.destination.outboundapi.OutboundApiConfig
import io.airbyte.integrations.destination.outboundapi.stats.SyncStats
import io.airbyte.integrations.destination.outboundapi.tracking.DeliveryRow
import io.airbyte.integrations.destination.outboundapi.tracking.DeliveryStatus
import io.airbyte.integrations.destination.outboundapi.tracking.TrackingRepository
import io.github.oshai.kotlinlogging.KotlinLogging
import java.time.LocalDateTime

private val logger = KotlinLogging.logger {}

/**
 * The delivery loop shared by records and retries:
 *
 * 1. route every item to the targets that take it (fan-out: one item may go to several targets);
 * 2. dedupe against the tracking table - an item already SUCCESS / REJECTED / GAVE_UP / waiting to retry with the
 *    same content hash is skipped;
 * 3. send ([TargetClient]) and record each item's result per target: SUCCESS, REJECTED (the target said no -
 *    re-sent only when the record changes), RETRY (kept with its item for the next sync's retry pass, exponential
 *    backoff) or GAVE_UP after max attempts.
 *
 * A failed delivery never fails the sync: the tracking table is the to-do list. The batch is recorded before
 * [deliver] returns, so Airbyte checkpoints only records whose outcome is durable.
 */
class DeliveryEngine(
    private val config: OutboundApiConfig,
    private val tracking: TrackingRepository,
    private val client: TargetClient,
    private val stats: SyncStats,
    private val mapper: ObjectMapper,
    private val clock: () -> LocalDateTime = LocalDateTime::now,
) {
    private val targetsByName = config.targets.associateBy { it.name }

    fun deliver(items: List<Item>) {
        if (items.isEmpty()) return
        for (target in config.targets) {
            val routed = items.filter { target.takes(it.stream, it.routeValue) }
            if (routed.isEmpty()) continue
            val known = if (config.delivery.dedupe) tracking.lookup(target.name, routed.map { it.stream to it.id }) else emptyMap()
            val toSend = ArrayList<Item>(routed.size)
            for (item in routed) {
                val prev = known[item.stream to item.id]
                if (config.delivery.dedupe && prev != null && prev.hash == item.hash && prev.status.final) {
                    stats.skipped(target.name)
                } else {
                    toSend.add(item)
                }
            }
            // A freshly read record starts its attempts over; only the retry pass continues a count.
            send(target, toSend, emptyMap())
        }
        val unrouted = items.count { item -> config.targets.none { it.takes(item.stream, item.routeValue) } }
        if (unrouted > 0) {
            stats.unrouted(unrouted)
            logger.warn { "$unrouted record(s) matched no target (check targets[].streams / route_values)" }
        }
    }

    /** Re-sends due RETRY items (oldest first) - run at the start of every sync. */
    fun retryPass() {
        val limit = config.delivery.retryPassLimit
        if (limit <= 0) return
        val due = tracking.dueRetries(clock(), limit)
        if (due.isEmpty()) return
        logger.info { "Retry pass: ${due.size} due item(s)" }
        due.groupBy { it.target }.forEach { (name, rows) ->
            val target = targetsByName[name]
            val items = rows.mapNotNull { row -> row.itemJson?.let { runCatching { Item.fromJson(mapper, it) }.getOrNull() } }
            if (target == null) {
                tracking.giveUp(name, rows.map { it.stream to it.recordKey }, "target '$name' is no longer configured", clock())
                return@forEach
            }
            send(target, items, rows.associate { (it.stream to it.recordKey) to it.attempts })
        }
    }

    private fun send(target: OutboundApiConfig.Target, items: List<Item>, previousAttempts: Map<Pair<String, String>, Int>) {
        if (items.isEmpty()) return
        val results = client.send(target, items)
        val now = clock()
        val rows = ArrayList<DeliveryRow>(items.size)
        for (result in results) {
            for (item in result.items) {
                val attempts = (previousAttempts[item.stream to item.id] ?: 0) + 1
                val status =
                    when (result.outcome) {
                        Outcome.SUCCESS -> DeliveryStatus.SUCCESS
                        Outcome.REJECTED -> DeliveryStatus.REJECTED
                        Outcome.RETRY -> if (attempts >= config.delivery.maxAttempts) DeliveryStatus.GAVE_UP else DeliveryStatus.RETRY
                    }
                rows.add(
                    DeliveryRow(
                        target = target.name,
                        stream = item.stream,
                        recordKey = item.id,
                        hash = item.hash,
                        status = status,
                        attempts = attempts,
                        httpStatus = result.httpStatus,
                        error = result.error?.take(2000),
                        receipt = result.receipt,
                        nextRetryAt = if (status == DeliveryStatus.RETRY) now.plusSeconds(backoff(attempts)) else null,
                        // GAVE_UP keeps its item too: an operator re-queues it with
                        // UPDATE ... SET status='RETRY', attempts=0, next_retry_at=now()
                        itemJson = if (status == DeliveryStatus.RETRY || status == DeliveryStatus.GAVE_UP) item.toJson(mapper) else null,
                        at = now,
                    )
                )
                stats.count(target.name, status)
            }
        }
        tracking.record(rows)
        tracking.logCalls(results, now, config.delivery.logRequestBodies)
    }

    fun backoff(attempts: Int): Long =
        minOf(config.delivery.retryMaxSeconds, config.delivery.retryBaseSeconds shl minOf(20, attempts - 1))
}
