/*
 * Copyright (c) 2026 Airbyte, Inc., all rights reserved.
 */

package io.airbyte.integrations.destination.mysql.config

import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import io.airbyte.cdk.Operation
import io.airbyte.cdk.command.ConfigurationSpecificationSupplier
import io.airbyte.cdk.db.jdbc.JdbcUtils
import io.airbyte.cdk.load.dataflow.config.model.AggregatePublishingConfig
import io.airbyte.cdk.load.table.DefaultTempTableNameGenerator
import io.airbyte.cdk.load.table.TempTableNameGenerator
import io.airbyte.cdk.ssh.SshConnectionOptions
import io.airbyte.cdk.ssh.SshKeyAuthTunnelMethod
import io.airbyte.cdk.ssh.SshNoTunnelMethod
import io.airbyte.cdk.ssh.SshPasswordAuthTunnelMethod
import io.airbyte.cdk.ssh.createTunnelSession
import io.airbyte.integrations.destination.mysql.spec.MySQLConfiguration
import io.airbyte.integrations.destination.mysql.spec.MySQLConfigurationFactory
import io.airbyte.integrations.destination.mysql.spec.MySQLSpecification
import io.airbyte.integrations.destination.mysql.spec.SslMode
import io.airbyte.integrations.destination.mysql.spec.SslModeDisabled
import io.airbyte.integrations.destination.mysql.spec.SslModePreferred
import io.airbyte.integrations.destination.mysql.spec.SslModeRequired
import io.airbyte.integrations.destination.mysql.spec.SslModeVerifyCa
import io.airbyte.integrations.destination.mysql.spec.SslModeVerifyIdentity
import io.micronaut.context.annotation.Factory
import io.micronaut.context.annotation.Requires
import jakarta.inject.Named
import jakarta.inject.Singleton
import java.io.PrintWriter
import java.nio.charset.StandardCharsets
import java.sql.Connection
import java.util.logging.Logger
import javax.sql.DataSource
import org.apache.sshd.common.util.net.SshdSocketAddress

internal const val DATA_SOURCE_CONNECTION_TIMEOUT_MS = 30000L
internal const val DATA_SOURCE_IDLE_TIMEOUT_MS = 600000L

@Factory
class MySQLBeanFactory {

    @Singleton
    fun tempTableNameGenerator(mysqlConfig: MySQLConfiguration): TempTableNameGenerator =
        DefaultTempTableNameGenerator(internalNamespace = mysqlConfig.internalTableSchema)

    @Singleton
    fun mysqlConfiguration(
        configFactory: MySQLConfigurationFactory,
        specFactory: ConfigurationSpecificationSupplier<MySQLSpecification>,
    ): MySQLConfiguration {
        val spec = specFactory.get()
        return configFactory.makeWithoutExceptionHandling(spec)
    }

    /** Helper to resolve the endpoint (either direct or through SSH tunnel) */
    @Singleton
    @Named("resolvedHost")
    fun resolvedHost(config: MySQLConfiguration): String {
        return when (val ssh = config.tunnelMethod) {
            is SshKeyAuthTunnelMethod,
            is SshPasswordAuthTunnelMethod -> {
                val remote = SshdSocketAddress(config.host, config.port)
                val sshConnectionOptions: SshConnectionOptions =
                    SshConnectionOptions.fromAdditionalProperties(emptyMap())
                val tunnel = createTunnelSession(remote, ssh, sshConnectionOptions)
                tunnel.address.hostName
            }
            is SshNoTunnelMethod,
            null -> config.host
        }
    }

    @Singleton
    @Named("resolvedPort")
    fun resolvedPort(config: MySQLConfiguration): Int {
        return when (val ssh = config.tunnelMethod) {
            is SshKeyAuthTunnelMethod,
            is SshPasswordAuthTunnelMethod -> {
                val remote = SshdSocketAddress(config.host, config.port)
                val sshConnectionOptions: SshConnectionOptions =
                    SshConnectionOptions.fromAdditionalProperties(emptyMap())
                val tunnel = createTunnelSession(remote, ssh, sshConnectionOptions)
                tunnel.address.port
            }
            is SshNoTunnelMethod,
            null -> config.port
        }
    }

    /**
     * Dummy [DataSource] for the spec operation. Spec doesn't have a configuration present, so we
     * cannot create the real data source. However, to avoid having to pull conditional checks on
     * every singleton related to using the data source, we can simply create a dummy one here so
     * that everything will be wired correctly even if all of those beans are unused when running
     * the spec operation.
     */
    @Singleton
    @Requires(property = Operation.PROPERTY, value = "spec")
    fun emptyMysqlDataSource(): DataSource {
        return object : DataSource {
            override fun getConnection(): Connection? = null
            override fun getConnection(username: String, password: String): Connection? = getConnection()
            override fun getLogWriter(): PrintWriter = PrintWriter(System.out.writer(StandardCharsets.UTF_8))
            override fun setLogWriter(out: PrintWriter) {}
            override fun setLoginTimeout(seconds: Int) {}
            override fun getLoginTimeout(): Int = 0
            override fun getParentLogger(): Logger = Logger.getGlobal()
            override fun <T : Any> unwrap(iface: Class<T>): T? = null
            override fun isWrapperFor(iface: Class<*>): Boolean = false
        }
    }

    @Singleton
    @Requires(property = Operation.PROPERTY, notEquals = "spec")
    fun mysqlDataSource(
        mysqlConfiguration: MySQLConfiguration,
        @Named("resolvedHost") resolvedHost: String,
        @Named("resolvedPort") resolvedPort: Int,
    ): HikariDataSource {
        val mysqlJdbcUrl = "jdbc:mysql://$resolvedHost:$resolvedPort/${mysqlConfiguration.database}"

        val datasourceConfig =
            HikariConfig().apply {
                connectionTimeout = DATA_SOURCE_CONNECTION_TIMEOUT_MS
                maximumPoolSize = 10
                minimumIdle = 0
                idleTimeout = DATA_SOURCE_IDLE_TIMEOUT_MS
                initializationFailTimeout = -1
                leakDetectionThreshold = DATA_SOURCE_CONNECTION_TIMEOUT_MS + 10000L
                maxLifetime = DATA_SOURCE_IDLE_TIMEOUT_MS + 10000L
                driverClassName = "com.mysql.cj.jdbc.Driver"
                jdbcUrl = mysqlJdbcUrl
                username = mysqlConfiguration.username
                password = mysqlConfiguration.password ?: ""

                // Required for LOAD DATA LOCAL INFILE bulk loading (see MySQLAirbyteClient /
                // MySQLDirectLoadSqlGenerator.loadDataInfile) and for our multi-statement upsert /
                // schema-evolution SQL scripts, which rely on sending several ';'-separated
                // statements in a single JDBC call (see MySQLDirectLoadSqlGenerator.upsertTable).
                addDataSourceProperty("allowLoadLocalInfile", "true")
                addDataSourceProperty("allowMultiQueries", "true")
                // MySQL 8's default auth plugin (caching_sha2_password) needs the server's RSA
                // public key to encrypt the password when the connection isn't already using TLS;
                // the driver refuses to fetch it unless this is explicitly allowed. This does not
                // weaken security: the password is still encrypted with that key before being sent,
                // it's unrelated to whether the connection itself is TLS-encrypted.
                addDataSourceProperty("allowPublicKeyRetrieval", "true")

                // Apply custom JDBC URL parameters first (if provided)
                mysqlConfiguration.jdbcUrlParams?.let { params ->
                    JdbcUtils.parseJdbcParameters(params).forEach { (key, value) ->
                        addDataSourceProperty(key, value)
                    }
                }

                // Apply SSL connection parameters after custom params, so SSL config takes
                // precedence.
                buildSslConnectionParams(mysqlConfiguration.sslMode).forEach { (key, value) ->
                    addDataSourceProperty(key, value)
                }
            }

        return HikariDataSource(datasourceConfig)
    }

    private fun buildSslConnectionParams(sslMode: SslMode): Map<String, String> {
        return when (sslMode) {
            is SslModeDisabled -> mapOf("sslMode" to "DISABLED")
            is SslModePreferred -> mapOf("sslMode" to "PREFERRED")
            is SslModeRequired -> mapOf("sslMode" to "REQUIRED")
            is SslModeVerifyCa -> {
                val password = sslMode.clientKeyPassword ?: MySQLSslKeystoreBuilder.randomPassword()
                val trustStore = MySQLSslKeystoreBuilder.buildTrustStore(sslMode.caCertificate, password)
                mapOf(
                    "sslMode" to "VERIFY_CA",
                    "trustCertificateKeyStoreUrl" to trustStore.toURI().toString(),
                    "trustCertificateKeyStoreType" to "JKS",
                    "trustCertificateKeyStorePassword" to password,
                )
            }
            is SslModeVerifyIdentity -> {
                val password = sslMode.clientKeyPassword ?: MySQLSslKeystoreBuilder.randomPassword()
                val trustStore = MySQLSslKeystoreBuilder.buildTrustStore(sslMode.caCertificate, password)
                val params =
                    mutableMapOf(
                        "sslMode" to "VERIFY_IDENTITY",
                        "trustCertificateKeyStoreUrl" to trustStore.toURI().toString(),
                        "trustCertificateKeyStoreType" to "JKS",
                        "trustCertificateKeyStorePassword" to password,
                    )
                if (!sslMode.clientCertificate.isNullOrBlank() && !sslMode.clientKey.isNullOrBlank()) {
                    val keyStore =
                        MySQLSslKeystoreBuilder.buildKeyStore(sslMode.clientCertificate, sslMode.clientKey, password)
                    params["clientCertificateKeyStoreUrl"] = keyStore.toURI().toString()
                    params["clientCertificateKeyStoreType"] = "PKCS12"
                    params["clientCertificateKeyStorePassword"] = password
                }
                params
            }
        }
    }

    @Singleton
    fun aggregatePublishingConfig(): AggregatePublishingConfig {
        return AggregatePublishingConfig()
    }
}
