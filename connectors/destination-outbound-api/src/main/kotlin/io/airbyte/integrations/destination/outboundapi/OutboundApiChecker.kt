/*
 * Copyright (c) 2026 Airbyte, Inc., all rights reserved.
 */

package io.airbyte.integrations.destination.outboundapi

import io.airbyte.cdk.load.check.DestinationCheckerV2
import io.airbyte.integrations.destination.outboundapi.OutboundApiConfig.AuthType
import io.airbyte.integrations.destination.outboundapi.delivery.TargetClient
import io.airbyte.integrations.destination.outboundapi.tracking.TrackingRepository
import jakarta.inject.Singleton
import java.net.URI

/**
 * Checks what can be checked without sending data: the tracking database (tables are created), every target URL
 * is well-formed, and every LOGIN target can log in. Status/delivery endpoints are POST-only, so they are not
 * called here.
 */
@Singleton
class OutboundApiChecker(
    private val config: OutboundApiConfig,
    private val tracking: TrackingRepository,
    private val client: TargetClient,
) : DestinationCheckerV2 {

    override fun check() {
        tracking.ensureSchema()
        config.targets.forEach { t ->
            val uri = URI.create(t.url)
            require(uri.scheme == "http" || uri.scheme == "https") { "Target ${t.name}: url must be http(s)" }
            if (t.auth.type == AuthType.LOGIN) {
                try {
                    client.loginToken(t, fresh = true)
                } catch (e: Exception) {
                    throw IllegalStateException("Target ${t.name}: login failed - ${e.message}", e)
                }
            }
        }
    }
}
