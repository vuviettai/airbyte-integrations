/*
 * Copyright (c) 2026 Airbyte, Inc., all rights reserved.
 */

package io.airbyte.integrations.destination.mysql.spec

import io.airbyte.cdk.ConfigErrorException
import io.airbyte.cdk.load.command.DestinationConfiguration
import io.airbyte.cdk.load.command.DestinationConfigurationFactory
import io.airbyte.cdk.load.table.DEFAULT_AIRBYTE_INTERNAL_NAMESPACE
import io.airbyte.cdk.ssh.SshTunnelMethodConfiguration
import io.airbyte.integrations.destination.mysql.schema.MySQLMetaColumns
import jakarta.inject.Singleton
import java.util.Base64

internal const val DEFAULT_INTERNAL_COLUMN_PREFIX = "_internal"
private val VALID_INTERNAL_COLUMN_PREFIX = Regex("^[A-Za-z0-9_]+$")

data class MySQLConfiguration(
    val host: String,
    val port: Int,
    val database: String,
    val username: String,
    val password: String?,
    val sslMode: SslMode,
    val jdbcUrlParams: String?,
    val legacyRawTablesOnly: Boolean,
    val internalTableSchema: String?,
    val internalColumnPrefix: String,
    val columnEncryption: ColumnEncryptionConfig,
    val tunnelMethod: SshTunnelMethodConfiguration?,
) : DestinationConfiguration() {
    /** Computes this connector's actual DB column names for Airbyte's meta columns. */
    val metaColumns: MySQLMetaColumns by lazy { MySQLMetaColumns(internalColumnPrefix) }
}

@Singleton
class MySQLConfigurationFactory :
    DestinationConfigurationFactory<MySQLSpecification, MySQLConfiguration> {
    override fun makeWithoutExceptionHandling(pojo: MySQLSpecification): MySQLConfiguration {
        return makeWithOverrides(spec = pojo)
    }

    fun makeWithOverrides(
        spec: MySQLSpecification,
        overrides: Map<String, String> = emptyMap()
    ): MySQLConfiguration {
        val columnEncryption = spec.columnEncryption ?: ColumnEncryptionDisabled()
        validateColumnEncryption(columnEncryption)
        val internalColumnPrefix = resolveInternalColumnPrefix(spec.internalColumnPrefix)

        return MySQLConfiguration(
            host = overrides.getOrDefault("host", spec.host),
            port = overrides.getOrDefault("port", spec.port.toString()).toInt(),
            database = overrides.getOrDefault("database", spec.database),
            username = overrides.getOrDefault("username", spec.username),
            password = overrides.getOrDefault("password", spec.password),
            sslMode = spec.sslMode ?: SslModePreferred(),
            jdbcUrlParams = overrides.getOrDefault("jdbcUrlParams", spec.jdbcUrlParams),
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
            internalColumnPrefix = internalColumnPrefix,
            columnEncryption = columnEncryption,
            tunnelMethod = spec.getTunnelMethodValue(),
        )
    }

    /**
     * Defaults to [DEFAULT_INTERNAL_COLUMN_PREFIX] ("_internal") when unset/blank. Validated
     * eagerly (like the encryption key below) since it's concatenated directly into every meta
     * column's DDL identifier - fail fast at config-build time rather than deep in the write path.
     */
    private fun resolveInternalColumnPrefix(rawPrefix: String?): String {
        val prefix = rawPrefix?.takeIf { it.isNotBlank() } ?: DEFAULT_INTERNAL_COLUMN_PREFIX
        if (!VALID_INTERNAL_COLUMN_PREFIX.matches(prefix)) {
            throw ConfigErrorException(
                "Internal Column Prefix must contain only letters, digits, and underscores; got \"$prefix\"."
            )
        }
        return prefix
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
