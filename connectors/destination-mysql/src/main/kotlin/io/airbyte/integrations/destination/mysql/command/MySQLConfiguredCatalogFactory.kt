/*
 * Copyright (c) 2026 Airbyte, Inc., all rights reserved.
 */

package io.airbyte.integrations.destination.mysql.command

import io.airbyte.cdk.command.CONNECTOR_CATALOG_PREFIX
import io.airbyte.cdk.command.ConfiguredCatalogFactory
import io.airbyte.cdk.command.ValidatedJsonUtils
import io.airbyte.protocol.models.v0.ConfiguredAirbyteCatalog
import io.github.oshai.kotlinlogging.KotlinLogging
import io.micronaut.context.annotation.Factory
import io.micronaut.context.annotation.Replaces
import io.micronaut.context.annotation.Requires
import io.micronaut.context.annotation.Value
import jakarta.inject.Singleton

private val log = KotlinLogging.logger {}

/**
 * Replaces the stock CDK [ConfiguredCatalogFactory]'s catalog-building bean.
 *
 * Direct Load destinations (this connector included) require every [ConfiguredAirbyteStream] to
 * carry a non-null `generationId`/`minimumGenerationId`/`syncId` - the stock
 * `io.airbyte.cdk.load.command.DestinationStreamFactory.make()` reads these directly and NPEs
 * ("getGenerationId(...) must not be null") if they're absent.
 *
 * As of this writing, self-hosted Airbyte OSS (verified against the `airbyte-platform` repo at
 * commit `04a309f5f9` / tag `v2.0.0-953-g04a309f5f9`, deployed here as platform version 2.2.0 via
 * abctl v0.30.4) never populates these fields on the actual sync-execution path: the only place in
 * the platform that sets them (`CatalogGenerationSetter`) is called exclusively from
 * `ConnectionsHandler.buildConnectionRead()`, which builds API responses for the UI - not from
 * `ReplicationInputHydrator`/`JobCreator`, which build what's actually sent to destination
 * containers during a real sync. So every Direct Load destination (not just this one) hits this
 * NPE when run against this kind of deployment.
 *
 * Since that's a platform-side gap outside this connector's control, this defaults missing
 * generation/sync IDs to 0 instead of failing. This is safe specifically because the platform
 * never sends a real (non-zero) generation bump either: every stream consistently looks like
 * "generation 0, minimum generation 0" to the Direct Load stream loaders, which only ever compare
 * `generationId >= minimumGenerationId` to decide whether to reuse or recreate a table - `0 >= 0`
 * is always true, so this never triggers an incorrect table recreation. If the platform starts
 * sending real generation info in the future, those (non-null) values pass through unchanged.
 */
@Factory
class MySQLConfiguredCatalogFactory {

    @Singleton
    @Requires(missingProperty = "${CONNECTOR_CATALOG_PREFIX}.resource")
    @Replaces(bean = ConfiguredAirbyteCatalog::class, factory = ConfiguredCatalogFactory::class)
    fun make(
        @Value("\${${CONNECTOR_CATALOG_PREFIX}.json}") json: String?,
    ): ConfiguredAirbyteCatalog {
        val catalog = ValidatedJsonUtils.parseOne(ConfiguredAirbyteCatalog::class.java, json ?: "{}")
        catalog.streams.forEach { configuredStream ->
            requireNotNull(configuredStream.stream.name) {
                "Configured catalog is missing stream name."
            }

            var patched = false
            if (configuredStream.generationId == null) {
                configuredStream.generationId = 0L
                patched = true
            }
            if (configuredStream.minimumGenerationId == null) {
                configuredStream.minimumGenerationId = 0L
                patched = true
            }
            if (configuredStream.syncId == null) {
                configuredStream.syncId = 0L
                patched = true
            }
            if (patched) {
                log.warn {
                    "Stream ${configuredStream.stream.namespace}.${configuredStream.stream.name} " +
                        "was missing generation_id/minimum_generation_id/sync_id from the platform " +
                        "- defaulting to 0. This is expected on Airbyte OSS deployments where the " +
                        "replication path doesn't yet populate these fields; see " +
                        "MySQLConfiguredCatalogFactory's KDoc for details."
                }
            }
        }
        return catalog
    }
}
