/*
 * Copyright (c) 2026 Airbyte, Inc., all rights reserved.
 */

package io.airbyte.integrations.destination.postgres.spec

import io.airbyte.cdk.ConfigErrorException
import io.airbyte.cdk.load.command.DestinationConfiguration
import io.airbyte.cdk.load.command.DestinationConfigurationFactory
import io.airbyte.cdk.load.table.DEFAULT_AIRBYTE_INTERNAL_NAMESPACE
import io.airbyte.cdk.ssh.SshTunnelMethodConfiguration
import jakarta.inject.Singleton
import java.util.Base64

data class PostgresConfiguration(
    val host: String,
    val port: Int,
    val database: String,
    val schema: String,
    val username: String,
    val password: String?,
    val ssl: Boolean,
    val sslMode: SslMode?,
    val jdbcUrlParams: String?,
    val cdcDeletionMode: CdcDeletionMode,
    val legacyRawTablesOnly: Boolean,
    val internalTableSchema: String?,
    val dropCascade: Boolean?,
    val unconstrainedNumber: Boolean?,
    val columnEncryption: ColumnEncryptionConfig,
    val tunnelMethod: SshTunnelMethodConfiguration?,
) : DestinationConfiguration()

@Singleton
class PostgresConfigurationFactory :
    DestinationConfigurationFactory<PostgresSpecification, PostgresConfiguration> {
    override fun makeWithoutExceptionHandling(pojo: PostgresSpecification): PostgresConfiguration {
        return makeWithOverrides(spec = pojo)
    }

    fun makeWithOverrides(
        spec: PostgresSpecification,
        overrides: Map<String, String> = emptyMap()
    ): PostgresConfiguration {
        val columnEncryption = spec.columnEncryption ?: ColumnEncryptionDisabled()
        validateColumnEncryption(columnEncryption)

        return PostgresConfiguration(
            host = overrides.getOrDefault("host", spec.host),
            port = overrides.getOrDefault("port", spec.port.toString()).toInt(),
            database = overrides.getOrDefault("database", spec.database),
            schema = overrides.getOrDefault("schema", spec.schema),
            username = overrides.getOrDefault("username", spec.username),
            password = overrides.getOrDefault("password", spec.password),
            ssl = spec.ssl ?: true,
            sslMode = spec.sslMode,
            jdbcUrlParams = overrides.getOrDefault("jdbcUrlParams", spec.jdbcUrlParams),
            cdcDeletionMode = spec.cdcDeletionMode ?: CdcDeletionMode.HARD_DELETE,
            legacyRawTablesOnly = spec.legacyRawTablesOnly ?: false,
            internalTableSchema =
                if (spec.legacyRawTablesOnly == true) {
                    if (spec.internalTableSchema.isNullOrBlank()) {
                        DEFAULT_AIRBYTE_INTERNAL_NAMESPACE
                    } else {
                        spec.internalTableSchema
                    }
                } else {
                    null
                },
            dropCascade = spec.dropCascade ?: false,
            unconstrainedNumber = spec.unconstrainedNumber ?: false,
            columnEncryption = columnEncryption,
            tunnelMethod = spec.getTunnelMethodValue()
        )
    }

    /**
     * Validates the encryption key format eagerly (at config-build time) rather than deep in the
     * write path, so a misconfigured key fails fast during `check`/`spec` rather than mid-sync.
     */
    private fun validateColumnEncryption(config: ColumnEncryptionConfig) {
        if (config !is ColumnEncryptionEnabled) return

        val decoded =
            try {
                Base64.getDecoder().decode(config.encryptionKey)
            } catch (e: IllegalArgumentException) {
                throw ConfigErrorException(
                    "Column encryption key must be valid base64.",
                    e,
                )
            }
        if (decoded.size != 32) {
            throw ConfigErrorException(
                "Column encryption key must decode to exactly 32 bytes (a 256-bit AES key); " +
                    "got ${decoded.size} bytes."
            )
        }
        config.encryptedColumns.forEach {
            require(it.stream.isNotBlank()) { "Every encrypted_columns entry must set 'stream'." }
            require(it.column.isNotBlank()) { "Every encrypted_columns entry must set 'column'." }
        }
    }
}
