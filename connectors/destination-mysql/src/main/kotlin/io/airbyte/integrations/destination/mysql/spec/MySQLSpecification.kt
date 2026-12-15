/*
 * Copyright (c) 2026 Airbyte, Inc., all rights reserved.
 */

package io.airbyte.integrations.destination.mysql.spec

import com.fasterxml.jackson.annotation.JsonGetter
import com.fasterxml.jackson.annotation.JsonIgnore
import com.fasterxml.jackson.annotation.JsonProperty
import com.fasterxml.jackson.annotation.JsonPropertyDescription
import com.fasterxml.jackson.annotation.JsonSetter
import com.fasterxml.jackson.annotation.JsonSubTypes
import com.fasterxml.jackson.annotation.JsonTypeInfo
import com.kjetland.jackson.jsonSchema.annotations.JsonSchemaDescription
import com.kjetland.jackson.jsonSchema.annotations.JsonSchemaInject
import com.kjetland.jackson.jsonSchema.annotations.JsonSchemaTitle
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings
import io.airbyte.cdk.command.AIRBYTE_CLOUD_ENV
import io.airbyte.cdk.command.ConfigurationSpecification
import io.airbyte.cdk.load.spec.DestinationSpecificationExtension
import io.airbyte.cdk.ssh.MicronautPropertiesFriendlySshTunnelMethodConfigurationSpecification
import io.airbyte.cdk.ssh.SshTunnelMethodConfiguration
import io.airbyte.protocol.models.v0.DestinationSyncMode
import io.micronaut.context.annotation.ConfigurationBuilder
import io.micronaut.context.annotation.Requires
import jakarta.inject.Singleton

sealed class MySQLSpecification : ConfigurationSpecification() {
    abstract val host: String
    abstract val port: Int
    abstract val database: String
    abstract val username: String
    abstract val password: String?
    abstract val sslMode: SslMode?
    abstract val jdbcUrlParams: String?
    abstract val internalTableSchema: String?
    abstract val internalColumnPrefix: String?
    abstract val legacyRawTablesOnly: Boolean?
    abstract val columnEncryption: ColumnEncryptionConfig?
    abstract fun getTunnelMethodValue(): SshTunnelMethodConfiguration?
}

@Singleton
@JsonSchemaTitle("MySQL Destination Specification")
@SuppressFBWarnings("NP_NONNULL_RETURN_VIOLATION")
@Requires(notEnv = [AIRBYTE_CLOUD_ENV])
class MySQLSpecificationOss : MySQLSpecification() {
    @get:JsonSchemaTitle("Host")
    @get:JsonPropertyDescription("Hostname of the database.")
    @get:JsonProperty("host")
    @get:JsonSchemaInject(json = """{"group": "connection", "order": 0}""")
    override val host: String = ""

    @get:JsonSchemaTitle("Port")
    @get:JsonPropertyDescription("Port of the database.")
    @get:JsonProperty("port")
    @get:JsonSchemaInject(
        json =
            """{"group": "connection", "order": 1, "minimum": 0, "maximum": 65536, "examples": ["3306"]}"""
    )
    override val port: Int = 3306

    @get:JsonSchemaTitle("Database Name")
    @get:JsonPropertyDescription(
        "Name of the database. MySQL has no separate \"schema\" concept - this database also acts as the namespace tables are written under."
    )
    @get:JsonProperty("database")
    @get:JsonSchemaInject(json = """{"group": "connection", "order": 2}""")
    override val database: String = ""

    @get:JsonSchemaTitle("Username")
    @get:JsonPropertyDescription("Username to access the database.")
    @get:JsonProperty("username")
    @get:JsonSchemaInject(json = """{"group": "connection", "order": 3}""")
    override val username: String = ""

    @get:JsonSchemaTitle("Password")
    @get:JsonPropertyDescription("Password associated with the username.")
    @get:JsonProperty("password")
    @get:JsonSchemaInject(json = """{"group": "connection", "order": 4, "airbyte_secret": true}""")
    override val password: String? = null

    @get:JsonSchemaTitle("SSL Modes")
    @get:JsonPropertyDescription(
        """SSL connection modes.
  <b>disabled</b> - Disables encryption of communication between Airbyte and the destination database.
  <b>preferred</b> - Allows unencrypted connections only if the destination database does not support encryption.
  <b>required</b> - Always require encryption. If the destination database server does not support encryption, connection will fail.
  <b>verify_ca</b> - Always require encryption and verify that the destination database server has a valid SSL certificate.
  <b>verify_identity</b> - This is the most secure mode. Always require encryption and verify the identity of the destination database server.
 See more information - <a href="https://dev.mysql.com/doc/connector-j/en/connector-j-reference-using-ssl.html"> in the docs</a>."""
    )
    @get:JsonProperty("ssl_mode")
    @get:JsonSchemaInject(json = """{"group": "connection", "order": 5}""")
    override val sslMode: SslMode? = null

    @get:JsonSchemaTitle("JDBC URL Params")
    @get:JsonPropertyDescription(
        """Additional properties to pass to the JDBC URL string when connecting to the database formatted as 'key=value' pairs separated by the symbol '&'. (example: key1=value1&key2=value2&key3=value3)."""
    )
    @get:JsonProperty("jdbc_url_params")
    @get:JsonSchemaInject(json = """{"group": "connection", "order": 6}""")
    override val jdbcUrlParams: String? = null

    @get:JsonSchemaTitle("Airbyte Internal Schema Name")
    @get:JsonPropertyDescription(
        """Airbyte will use this database for various internal tables. In legacy raw tables mode, the raw tables will be stored in this database. Defaults to "airbyte_internal".""",
    )
    @get:JsonProperty("raw_data_schema")
    @get:JsonSchemaInject(json = """{"group": "connection", "order": 7}""")
    override val internalTableSchema: String? = null

    @get:JsonSchemaTitle("Internal Column Prefix")
    @get:JsonPropertyDescription(
        """Prefix used for Airbyte's own system/metadata columns (e.g. "generation_id" becomes "${'$'}{prefix}_generation_id"), instead of the default "_airbyte" prefix. Defaults to "_internal".""",
    )
    @get:JsonProperty("internal_column_prefix")
    @get:JsonSchemaInject(json = """{"group": "connection", "order": 8}""")
    override val internalColumnPrefix: String? = null

    @get:JsonSchemaTitle(
        "Disable Final Tables. (WARNING! Unstable option; Columns in raw table schema might change between versions)"
    )
    @get:JsonPropertyDescription(
        """Disable Writing Final Tables. WARNING! The data format in _airbyte_data is likely stable but there are no guarantees that other metadata columns will remain the same in future versions""",
    )
    @get:JsonProperty("disable_type_dedupe")
    @get:JsonSchemaInject(json = """{"group": "connection", "order": 9}""")
    @Suppress("RedundantNullableReturnType")
    override val legacyRawTablesOnly: Boolean? = false

    @get:JsonSchemaTitle("Column-Level Encryption")
    @get:JsonPropertyDescription(
        """Encrypt specific columns with AES-256-GCM before they are written to MySQL. This is opt-in and applies in addition to (not instead of) SSL/TLS-in-transit encryption above. See the field description for important limitations (no decryption on read, no key rotation, encrypted columns cannot be primary keys or cursors)."""
    )
    @get:JsonProperty("column_encryption")
    @get:JsonSchemaInject(json = """{"group": "advanced", "order": 10}""")
    override val columnEncryption: ColumnEncryptionConfig? = null

    @JsonIgnore
    @ConfigurationBuilder(configurationPrefix = "tunnel_method")
    val tunnelMethod = MicronautPropertiesFriendlySshTunnelMethodConfigurationSpecification()

    @JsonIgnore var tunnelMethodJson: SshTunnelMethodConfiguration? = null

    @JsonSetter("tunnel_method")
    fun setTunnelMethodValue(value: SshTunnelMethodConfiguration?) {
        tunnelMethodJson = value
    }

    @JsonGetter("tunnel_method")
    @JsonSchemaTitle("SSH Tunnel Method")
    @JsonPropertyDescription(
        "Whether to initiate an SSH tunnel before connecting to the database, and if so, which kind of authentication to use.",
    )
    @JsonSchemaInject(json = """{"group": "connection", "order": 11}""")
    @Suppress("RedundantNullableReturnType")
    override fun getTunnelMethodValue(): SshTunnelMethodConfiguration? =
        tunnelMethodJson ?: tunnelMethod.asSshTunnelMethod()
}

@Singleton
@JsonSchemaTitle("MySQL Destination Specification")
@SuppressFBWarnings("NP_NONNULL_RETURN_VIOLATION")
@Requires(env = [AIRBYTE_CLOUD_ENV])
class MySQLSpecificationCloud : MySQLSpecification() {
    @get:JsonSchemaTitle("Host")
    @get:JsonPropertyDescription("Hostname of the database.")
    @get:JsonProperty("host")
    @get:JsonSchemaInject(json = """{"group": "connection", "order": 0}""")
    override val host: String = ""

    @get:JsonSchemaTitle("Port")
    @get:JsonPropertyDescription("Port of the database.")
    @get:JsonProperty("port")
    @get:JsonSchemaInject(
        json =
            """{"group": "connection", "order": 1, "minimum": 0, "maximum": 65536, "examples": ["3306"]}"""
    )
    override val port: Int = 3306

    @get:JsonSchemaTitle("Database Name")
    @get:JsonPropertyDescription(
        "Name of the database. MySQL has no separate \"schema\" concept - this database also acts as the namespace tables are written under."
    )
    @get:JsonProperty("database")
    @get:JsonSchemaInject(json = """{"group": "connection", "order": 2}""")
    override val database: String = ""

    @get:JsonSchemaTitle("Username")
    @get:JsonPropertyDescription("Username to access the database.")
    @get:JsonProperty("username")
    @get:JsonSchemaInject(json = """{"group": "connection", "order": 3}""")
    override val username: String = ""

    @get:JsonSchemaTitle("Password")
    @get:JsonPropertyDescription("Password associated with the username.")
    @get:JsonProperty("password")
    @get:JsonSchemaInject(json = """{"group": "connection", "order": 4, "airbyte_secret": true}""")
    override val password: String? = null

    @get:JsonSchemaTitle("SSL Modes")
    @get:JsonPropertyDescription(
        """SSL connection modes.
  <b>disabled</b> - Disables encryption of communication between Airbyte and the destination database.
  <b>preferred</b> - Allows unencrypted connections only if the destination database does not support encryption.
  <b>required</b> - Always require encryption. If the destination database server does not support encryption, connection will fail.
  <b>verify_ca</b> - Always require encryption and verify that the destination database server has a valid SSL certificate.
  <b>verify_identity</b> - This is the most secure mode. Always require encryption and verify the identity of the destination database server.
 See more information - <a href="https://dev.mysql.com/doc/connector-j/en/connector-j-reference-using-ssl.html"> in the docs</a>."""
    )
    @get:JsonProperty("ssl_mode")
    @get:JsonSchemaInject(json = """{"group": "connection", "order": 5}""")
    override val sslMode: SslMode? = SslModeRequired()

    @get:JsonSchemaTitle("JDBC URL Params")
    @get:JsonPropertyDescription(
        """Additional properties to pass to the JDBC URL string when connecting to the database formatted as 'key=value' pairs separated by the symbol '&'. (example: key1=value1&key2=value2&key3=value3)."""
    )
    @get:JsonProperty("jdbc_url_params")
    @get:JsonSchemaInject(json = """{"group": "connection", "order": 6}""")
    override val jdbcUrlParams: String? = null

    @get:JsonSchemaTitle("Airbyte Internal Schema Name")
    @get:JsonPropertyDescription(
        """Airbyte will use this database for various internal tables. In legacy raw tables mode, the raw tables will be stored in this database. Defaults to "airbyte_internal".""",
    )
    @get:JsonProperty("raw_data_schema")
    @get:JsonSchemaInject(json = """{"group": "connection", "order": 7}""")
    override val internalTableSchema: String? = null

    @get:JsonSchemaTitle("Internal Column Prefix")
    @get:JsonPropertyDescription(
        """Prefix used for Airbyte's own system/metadata columns (e.g. "generation_id" becomes "${'$'}{prefix}_generation_id"), instead of the default "_airbyte" prefix. Defaults to "_internal".""",
    )
    @get:JsonProperty("internal_column_prefix")
    @get:JsonSchemaInject(json = """{"group": "connection", "order": 8}""")
    override val internalColumnPrefix: String? = null

    @get:JsonSchemaTitle(
        "Disable Final Tables. (WARNING! Unstable option; Columns in raw table schema might change between versions)"
    )
    @get:JsonPropertyDescription(
        """Disable Writing Final Tables. WARNING! The data format in _airbyte_data is likely stable but there are no guarantees that other metadata columns will remain the same in future versions""",
    )
    @get:JsonProperty("disable_type_dedupe")
    @get:JsonSchemaInject(json = """{"group": "connection", "order": 9}""")
    @Suppress("RedundantNullableReturnType")
    override val legacyRawTablesOnly: Boolean? = false

    @get:JsonSchemaTitle("Column-Level Encryption")
    @get:JsonPropertyDescription(
        """Encrypt specific columns with AES-256-GCM before they are written to MySQL. This is opt-in and applies in addition to (not instead of) SSL/TLS-in-transit encryption above. See the field description for important limitations (no decryption on read, no key rotation, encrypted columns cannot be primary keys or cursors)."""
    )
    @get:JsonProperty("column_encryption")
    @get:JsonSchemaInject(json = """{"group": "advanced", "order": 10}""")
    override val columnEncryption: ColumnEncryptionConfig? = null

    @JsonIgnore
    @ConfigurationBuilder(configurationPrefix = "tunnel_method")
    val tunnelMethod = MicronautPropertiesFriendlySshTunnelMethodConfigurationSpecification()

    @JsonIgnore var tunnelMethodJson: SshTunnelMethodConfiguration? = null

    @JsonSetter("tunnel_method")
    fun setTunnelMethodValue(value: SshTunnelMethodConfiguration?) {
        tunnelMethodJson = value
    }

    @JsonGetter("tunnel_method")
    @JsonSchemaTitle("SSH Tunnel Method")
    @JsonPropertyDescription(
        "Whether to initiate an SSH tunnel before connecting to the database, and if so, which kind of authentication to use.",
    )
    @JsonSchemaInject(json = """{"group": "connection", "order": 11}""")
    @Suppress("RedundantNullableReturnType")
    override fun getTunnelMethodValue(): SshTunnelMethodConfiguration? =
        tunnelMethodJson ?: tunnelMethod.asSshTunnelMethod()
}

@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "mode")
@JsonSubTypes(
    JsonSubTypes.Type(value = SslModeDisabled::class, name = SslModeDisabled.MODE),
    JsonSubTypes.Type(value = SslModePreferred::class, name = SslModePreferred.MODE),
    JsonSubTypes.Type(value = SslModeRequired::class, name = SslModeRequired.MODE),
    JsonSubTypes.Type(value = SslModeVerifyCa::class, name = SslModeVerifyCa.MODE),
    JsonSubTypes.Type(value = SslModeVerifyIdentity::class, name = SslModeVerifyIdentity.MODE),
)
sealed interface SslMode {
    @get:JsonProperty("mode") val mode: String
}

@JsonSchemaTitle("disabled")
@JsonSchemaDescription("Disable SSL.")
class SslModeDisabled : SslMode {
    companion object {
        const val MODE = "disabled"
    }
    override val mode: String = MODE
}

@JsonSchemaTitle("preferred")
@JsonSchemaDescription("Preferred SSL mode.")
class SslModePreferred : SslMode {
    companion object {
        const val MODE = "preferred"
    }
    override val mode: String = MODE
}

@JsonSchemaTitle("required")
@JsonSchemaDescription("Require SSL mode.")
class SslModeRequired : SslMode {
    companion object {
        const val MODE = "required"
    }
    override val mode: String = MODE
}

@JsonSchemaTitle("verify_ca")
@JsonSchemaDescription("Verify-CA SSL mode.")
data class SslModeVerifyCa(
    @get:JsonSchemaTitle("CA Certificate")
    @get:JsonPropertyDescription("CA certificate")
    @get:JsonProperty("ca_certificate")
    @get:JsonSchemaInject(json = """{"airbyte_secret": true, "multiline": true, "order": 1}""")
    val caCertificate: String = "",
    @get:JsonSchemaTitle("Client Key Password")
    @get:JsonPropertyDescription(
        "Password for the generated keystore. This field is optional. If you do not add it - the password will be generated automatically."
    )
    @get:JsonProperty("client_key_password")
    @get:JsonSchemaInject(json = """{"airbyte_secret": true, "order": 2}""")
    val clientKeyPassword: String? = null
) : SslMode {
    companion object {
        const val MODE = "verify_ca"
    }
    override val mode: String = MODE
}

@JsonSchemaTitle("verify_identity")
@JsonSchemaDescription("Verify-identity SSL mode.")
data class SslModeVerifyIdentity(
    @get:JsonSchemaTitle("CA Certificate")
    @get:JsonPropertyDescription("CA certificate")
    @get:JsonProperty("ca_certificate")
    @get:JsonSchemaInject(json = """{"airbyte_secret": true, "multiline": true, "order": 1}""")
    val caCertificate: String = "",
    @get:JsonSchemaTitle("Client Certificate")
    @get:JsonPropertyDescription("Client certificate (optional, for mutual TLS)")
    @get:JsonProperty("client_certificate")
    @get:JsonSchemaInject(json = """{"airbyte_secret": true, "multiline": true, "order": 2}""")
    val clientCertificate: String? = null,
    @get:JsonSchemaTitle("Client Key")
    @get:JsonPropertyDescription("Client key (optional, for mutual TLS)")
    @get:JsonProperty("client_key")
    @get:JsonSchemaInject(json = """{"airbyte_secret": true, "multiline": true, "order": 3}""")
    val clientKey: String? = null,
    @get:JsonSchemaTitle("Client Key Password")
    @get:JsonPropertyDescription(
        "Password for the generated keystore. This field is optional. If you do not add it - the password will be generated automatically."
    )
    @get:JsonProperty("client_key_password")
    @get:JsonSchemaInject(json = """{"airbyte_secret": true, "order": 4}""")
    val clientKeyPassword: String? = null
) : SslMode {
    companion object {
        const val MODE = "verify_identity"
    }
    override val mode: String = MODE
}

@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "mode")
@JsonSubTypes(
    JsonSubTypes.Type(value = ColumnEncryptionDisabled::class, name = ColumnEncryptionDisabled.MODE),
    JsonSubTypes.Type(value = ColumnEncryptionEnabled::class, name = ColumnEncryptionEnabled.MODE),
)
sealed interface ColumnEncryptionConfig {
    @get:JsonProperty("mode") val mode: String
}

@JsonSchemaTitle("disabled")
@JsonSchemaDescription("Do not encrypt any columns.")
class ColumnEncryptionDisabled : ColumnEncryptionConfig {
    companion object {
        const val MODE = "disabled"
    }
    override val mode: String = MODE
}

@JsonSchemaTitle("enabled")
@JsonSchemaDescription(
    "Encrypt the configured columns with AES-256-GCM before writing them to MySQL."
)
data class ColumnEncryptionEnabled(
    @get:JsonSchemaTitle("Encryption Key")
    @get:JsonPropertyDescription(
        "Base64-encoded 256-bit (32 byte) AES key used to encrypt the configured columns. " +
            "Generate one with e.g. `openssl rand -base64 32`. There is no key rotation in this " +
            "version: changing this key means previously-synced encrypted values can no longer be " +
            "decrypted with the new key."
    )
    @get:JsonProperty("encryption_key")
    @get:JsonSchemaInject(json = """{"airbyte_secret": true, "order": 1}""")
    val encryptionKey: String = "",
    @get:JsonSchemaTitle("Encrypted Columns")
    @get:JsonPropertyDescription(
        "The specific stream/column pairs to encrypt. The column name must be the FINAL " +
            "destination column name (after Airbyte's name normalization). Encrypted columns are " +
            "stored as opaque base64 text and cannot be used as a primary key or cursor."
    )
    @get:JsonProperty("encrypted_columns")
    @get:JsonSchemaInject(json = """{"order": 2}""")
    val encryptedColumns: List<EncryptedColumnRef> = emptyList(),
) : ColumnEncryptionConfig {
    companion object {
        const val MODE = "enabled"
    }
    override val mode: String = MODE
}

data class EncryptedColumnRef(
    @get:JsonSchemaTitle("Namespace")
    @get:JsonPropertyDescription(
        "Optional. The stream's namespace. If omitted, this rule matches the stream name in any namespace."
    )
    @get:JsonProperty("namespace")
    val namespace: String? = null,
    @get:JsonSchemaTitle("Stream Name")
    @get:JsonPropertyDescription("The stream name.")
    @get:JsonProperty("stream")
    val stream: String = "",
    @get:JsonSchemaTitle("Column Name")
    @get:JsonPropertyDescription("The final (post-mapping) destination column name to encrypt.")
    @get:JsonProperty("column")
    val column: String = "",
)

@Singleton
class MySQLSpecificationExtension : DestinationSpecificationExtension {
    override val supportedSyncModes =
        listOf(
            DestinationSyncMode.OVERWRITE,
            DestinationSyncMode.APPEND,
            DestinationSyncMode.APPEND_DEDUP,
        )
    override val supportsIncremental = true
    override val groups =
        listOf(
            DestinationSpecificationExtension.Group("connection", "Connection"),
            DestinationSpecificationExtension.Group("advanced", "Advanced"),
        )
}
