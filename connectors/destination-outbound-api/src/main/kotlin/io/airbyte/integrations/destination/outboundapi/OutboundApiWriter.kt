/*
 * Copyright (c) 2026 Airbyte, Inc., all rights reserved.
 */

package io.airbyte.integrations.destination.outboundapi

import io.airbyte.cdk.load.command.DestinationStream
import io.airbyte.cdk.load.state.DestinationFailure
import io.airbyte.cdk.load.write.DestinationWriter
import io.airbyte.cdk.load.write.StreamLoader
import io.airbyte.integrations.destination.outboundapi.delivery.DeliveryEngine
import io.airbyte.integrations.destination.outboundapi.stats.SyncStats
import io.airbyte.integrations.destination.outboundapi.tracking.TrackingRepository
import io.github.oshai.kotlinlogging.KotlinLogging
import jakarta.inject.Singleton

private val logger = KotlinLogging.logger {}

@Singleton
class OutboundApiWriter(
    private val tracking: TrackingRepository,
    private val engine: DeliveryEngine,
    private val stats: SyncStats,
) : DestinationWriter {

    /** Tracking tables first, then the items earlier syncs left to retry - before any new record is read. */
    override suspend fun setup() {
        super.setup()
        tracking.ensureSchema()
        engine.retryPass()
    }

    override fun createStreamLoader(stream: DestinationStream): StreamLoader = OutboundApiStreamLoader(stream)

    override suspend fun teardown(destinationFailure: DestinationFailure?) {
        logger.info { "Outbound API sync finished: ${stats.summary()}" }
        super.teardown(destinationFailure)
    }
}

class OutboundApiStreamLoader(override val stream: DestinationStream) : StreamLoader
