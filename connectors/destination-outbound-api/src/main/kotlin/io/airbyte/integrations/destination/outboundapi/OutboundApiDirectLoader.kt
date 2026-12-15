/*
 * Copyright (c) 2026 Airbyte, Inc., all rights reserved.
 */

package io.airbyte.integrations.destination.outboundapi

import io.airbyte.cdk.load.command.DestinationStream
import io.airbyte.cdk.load.message.DestinationRecordRaw
import io.airbyte.cdk.load.write.DirectLoader
import io.airbyte.cdk.load.write.DirectLoaderFactory
import io.airbyte.integrations.destination.outboundapi.delivery.DeliveryEngine
import io.airbyte.integrations.destination.outboundapi.delivery.Item
import io.airbyte.integrations.destination.outboundapi.delivery.RecordMapper
import io.airbyte.integrations.destination.outboundapi.stats.SyncStats
import io.github.oshai.kotlinlogging.KotlinLogging
import jakarta.inject.Singleton

private val logger = KotlinLogging.logger {}

/**
 * Buffers up to delivery.batch_records records of one stream, then delivers them ([DeliveryEngine]) and returns
 * [DirectLoader.Complete]: Airbyte checkpoints the batch only after every item of it has a durable outcome in the
 * tracking table (SUCCESS / REJECTED / RETRY / GAVE_UP), so a crash re-reads at most the batch in flight.
 */
class OutboundApiDirectLoader(
    private val stream: String,
    private val mapper: RecordMapper,
    private val engine: DeliveryEngine,
    private val batchRecords: Int,
    private val stats: SyncStats,
) : DirectLoader {

    private val buffer = ArrayList<Item>()

    override suspend fun accept(record: DestinationRecordRaw): DirectLoader.DirectLoadResult {
        buffer.add(mapper.toItem(stream, record.asJsonRecord()))
        if (buffer.size >= batchRecords) {
            flush()
            return DirectLoader.Complete
        }
        return DirectLoader.Incomplete
    }

    override suspend fun finish() = flush()

    private fun flush() {
        if (buffer.isEmpty()) return
        engine.deliver(buffer.toList())
        logger.info { "Stream $stream: batch of ${buffer.size} record(s) delivered - ${stats.summary()}" }
        buffer.clear()
    }

    override fun close() {}
}

@Singleton
class OutboundApiDirectLoaderFactory(
    private val config: OutboundApiConfig,
    private val mapper: RecordMapper,
    private val engine: DeliveryEngine,
    private val stats: SyncStats,
) : DirectLoaderFactory<OutboundApiDirectLoader> {
    override fun create(streamDescriptor: DestinationStream.Descriptor, part: Int): OutboundApiDirectLoader =
        OutboundApiDirectLoader(streamName(streamDescriptor), mapper, engine, config.delivery.batchRecords, stats)

    companion object {
        fun streamName(d: DestinationStream.Descriptor): String = d.namespace?.let { "$it.${d.name}" } ?: d.name
    }
}
