/*
 * Copyright (c) 2026 Airbyte, Inc., all rights reserved.
 */

package io.airbyte.integrations.destination.outboundapi

import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import io.airbyte.cdk.Operation
import io.airbyte.cdk.load.check.CheckOperationV2
import io.airbyte.cdk.load.lowcode.DeclarativeDestinationFactory
import io.airbyte.cdk.load.spec.DeclarativeCdkConfiguration
import io.airbyte.cdk.output.OutputConsumer
import io.airbyte.cdk.spec.SpecificationFactory
import io.airbyte.cdk.util.Jsons
import com.fasterxml.jackson.databind.ObjectMapper
import io.airbyte.integrations.destination.outboundapi.delivery.DeliveryEngine
import io.airbyte.integrations.destination.outboundapi.delivery.RecordMapper
import io.airbyte.integrations.destination.outboundapi.delivery.TargetClient
import io.airbyte.integrations.destination.outboundapi.stats.SyncStats
import io.airbyte.integrations.destination.outboundapi.tracking.TrackingDbDialect
import io.airbyte.integrations.destination.outboundapi.tracking.TrackingRepository
import io.micronaut.context.annotation.Factory as MicronautFactory
import io.micronaut.context.annotation.Primary
import io.micronaut.context.annotation.Requires
import io.micronaut.context.annotation.Value
import jakarta.inject.Singleton
import javax.sql.DataSource

@MicronautFactory
class OutboundApiBeanFactory {

    @Singleton
    fun connectorFactory(
        @Value("\${airbyte.connector.config.json}") configAsJsonString: String? = null,
    ): DeclarativeDestinationFactory =
        DeclarativeDestinationFactory(configAsJsonString?.let { Jsons.readTree(it) })

    /** CDK-level configuration (no object storage / DLQ); the connector's own settings are [OutboundApiConfig]. */
    @Primary
    @Singleton
    fun cdkConfiguration(factory: DeclarativeDestinationFactory): DeclarativeCdkConfiguration = factory.cdkConfiguration

    @Primary
    @Singleton
    fun specificationFactory(
        factory: DeclarativeDestinationFactory,
    ): SpecificationFactory = factory.createSpecificationFactory()

    @Singleton
    fun discover(factory: DeclarativeDestinationFactory) =
        OutboundApiDiscoverer(factory.createOperationProvider())

    @Singleton
    fun outboundApiConfig(factory: DeclarativeDestinationFactory): OutboundApiConfig {
        val config =
            factory.config
                ?: throw IllegalArgumentException(
                    "Configuration was not provided and therefore the connector can't be initialized"
                )
        return OutboundApiConfig.from(config)
    }

    @Singleton fun mapper(): ObjectMapper = ObjectMapper()

    @Singleton fun stats(): SyncStats = SyncStats()

    @Singleton fun targetClient(mapper: ObjectMapper): TargetClient = TargetClient(mapper)

    @Singleton
    fun recordMapper(config: OutboundApiConfig, mapper: ObjectMapper): RecordMapper = RecordMapper(config.record, mapper)

    @Singleton
    fun trackingRepository(dataSource: DataSource, config: OutboundApiConfig): TrackingRepository =
        TrackingRepository(dataSource, config.tracking)

    @Singleton
    fun deliveryEngine(
        config: OutboundApiConfig,
        tracking: TrackingRepository,
        client: TargetClient,
        stats: SyncStats,
        mapper: ObjectMapper,
    ): DeliveryEngine = DeliveryEngine(config, tracking, client, stats, mapper)

    @Singleton
    fun dataSource(config: OutboundApiConfig): DataSource {
        val db = config.tracking
        val dialect = TrackingDbDialect.forType(db.dbType)
        val hikariConfig = HikariConfig()
        hikariConfig.jdbcUrl = dialect.jdbcUrl(db.host, db.port, db.database)
        hikariConfig.username = db.username
        hikariConfig.password = db.password
        hikariConfig.driverClassName = dialect.driverClassName
        hikariConfig.maximumPoolSize = 5
        hikariConfig.poolName = "outbound-api-tracking-pool"
        return HikariDataSource(hikariConfig)
    }

    @Primary
    @Singleton
    @Requires(property = Operation.PROPERTY, value = "check")
    @Requires(env = ["destination"])
    fun checkOperation(
        checker: OutboundApiChecker,
        outputConsumer: OutputConsumer,
    ): Operation = CheckOperationV2(checker, outputConsumer)
}
