/*
 * Copyright (c) 2026 Airbyte, Inc., all rights reserved.
 */

package io.airbyte.integrations.destination.mysql.config

import io.airbyte.cdk.ConfigErrorException
import java.io.ByteArrayInputStream
import java.io.File
import java.security.KeyFactory
import java.security.KeyStore
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Base64

/**
 * Builds connector-local (not JVM-global) Java keystores from user-supplied PEM certificates, for
 * MySQL Connector/J's `trustCertificateKeyStoreUrl`/`clientCertificateKeyStoreUrl` SSL properties.
 *
 * This deliberately avoids Postgres's approach (`PostgresSslConnectionUtils`), which shells out to
 * `keytool`/`openssl` and mutates JVM-global `javax.net.ssl.trustStore` system properties. Building
 * the keystore in-process with `java.security.KeyStore` and passing it as a HikariCP
 * per-datasource property keeps the trust configuration scoped to this connector's own connection
 * pool.
 */
internal object MySQLSslKeystoreBuilder {
    private val secureRandom = SecureRandom()

    fun buildTrustStore(caCertificatePem: String, password: String): File {
        val cert = parseCertificate(caCertificatePem, "CA certificate")
        val keyStore = KeyStore.getInstance("JKS")
        keyStore.load(null, null)
        keyStore.setCertificateEntry("ca", cert)
        return writeKeystore(keyStore, password, "mysql-truststore", ".jks")
    }

    fun buildKeyStore(clientCertificatePem: String, clientKeyPem: String, password: String): File {
        val cert = parseCertificate(clientCertificatePem, "client certificate")
        val privateKey = parsePrivateKey(clientKeyPem)
        val keyStore = KeyStore.getInstance("PKCS12")
        keyStore.load(null, null)
        keyStore.setKeyEntry("client", privateKey, password.toCharArray(), arrayOf(cert))
        return writeKeystore(keyStore, password, "mysql-keystore", ".p12")
    }

    fun randomPassword(): String {
        val bytes = ByteArray(24)
        secureRandom.nextBytes(bytes)
        return Base64.getEncoder().encodeToString(bytes)
    }

    private fun parseCertificate(pem: String, fieldDescription: String): X509Certificate {
        return try {
            val factory = CertificateFactory.getInstance("X.509")
            factory.generateCertificate(ByteArrayInputStream(pem.toByteArray(Charsets.UTF_8)))
                as X509Certificate
        } catch (e: Exception) {
            throw ConfigErrorException("Failed to parse $fieldDescription as a PEM X.509 certificate.", e)
        }
    }

    private fun parsePrivateKey(pem: String): PrivateKey {
        if (!pem.contains("BEGIN PRIVATE KEY")) {
            throw ConfigErrorException(
                "Client key must be in unencrypted PKCS#8 PEM format (\"-----BEGIN PRIVATE KEY-----\"). " +
                    "If you have a PKCS#1 key (\"-----BEGIN RSA PRIVATE KEY-----\"), convert it first with: " +
                    "openssl pkcs8 -topk8 -nocrypt -in old_key.pem -out new_key.pem"
            )
        }
        val cleaned =
            pem.replace("-----BEGIN PRIVATE KEY-----", "")
                .replace("-----END PRIVATE KEY-----", "")
                .replace("\\s".toRegex(), "")
        val keySpec =
            try {
                PKCS8EncodedKeySpec(Base64.getDecoder().decode(cleaned))
            } catch (e: IllegalArgumentException) {
                throw ConfigErrorException("Failed to base64-decode the client key.", e)
            }
        return try {
            KeyFactory.getInstance("RSA").generatePrivate(keySpec)
        } catch (e: Exception) {
            try {
                KeyFactory.getInstance("EC").generatePrivate(keySpec)
            } catch (e2: Exception) {
                throw ConfigErrorException("Failed to parse client key as RSA or EC PKCS#8.", e2)
            }
        }
    }

    private fun writeKeystore(keyStore: KeyStore, password: String, prefix: String, suffix: String): File {
        val file = File.createTempFile(prefix, suffix)
        file.deleteOnExit()
        file.outputStream().use { keyStore.store(it, password.toCharArray()) }
        return file
    }
}
