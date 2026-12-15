/*
 * Copyright (c) 2026 Airbyte, Inc., all rights reserved.
 */

package io.airbyte.integrations.destination.outboundapi.stats

import io.airbyte.integrations.destination.outboundapi.tracking.DeliveryStatus
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/** Per-target counters for this sync, logged after each batch and at the end. */
class SyncStats {
    private val counters = ConcurrentHashMap<String, AtomicLong>()
    private val unrouted = AtomicLong()

    private fun inc(key: String, by: Long = 1) = counters.computeIfAbsent(key) { AtomicLong() }.addAndGet(by)

    fun count(target: String, status: DeliveryStatus) = inc("$target.${status.name.lowercase()}")

    fun skipped(target: String) = inc("$target.unchanged_skipped")

    fun unrouted(n: Int) = unrouted.addAndGet(n.toLong())

    fun get(key: String): Long = counters[key]?.get() ?: 0

    fun summary(): String =
        (counters.entries.sortedBy { it.key }.map { "${it.key}=${it.value.get()}" } +
            listOfNotNull(unrouted.get().takeIf { it > 0 }?.let { "unrouted=$it" }))
            .joinToString(", ").ifEmpty { "nothing delivered" }
}
