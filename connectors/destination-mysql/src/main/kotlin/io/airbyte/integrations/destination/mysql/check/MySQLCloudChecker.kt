/*
 * Copyright (c) 2026 Airbyte, Inc., all rights reserved.
 */

package io.airbyte.integrations.destination.mysql.check

import io.airbyte.cdk.command.AIRBYTE_CLOUD_ENV
import io.airbyte.cdk.load.check.DestinationChecker
import io.airbyte.cdk.ssh.SshNoTunnelMethod
import io.airbyte.integrations.destination.mysql.client.MySQLAirbyteClient
import io.airbyte.integrations.destination.mysql.spec.MySQLConfiguration
import io.airbyte.integrations.destination.mysql.spec.SslModeRequired
import io.airbyte.integrations.destination.mysql.spec.SslModeVerifyCa
import io.airbyte.integrations.destination.mysql.spec.SslModeVerifyIdentity
import io.micronaut.context.annotation.Requires
import jakarta.inject.Inject
import jakarta.inject.Singleton

@Singleton
@Requires(env = [AIRBYTE_CLOUD_ENV])
class MySQLCloudChecker(
    private val mysqlConfiguration: MySQLConfiguration,
    private val mysqlOssChecker: MySQLOssChecker,
) : DestinationChecker {

    @Inject
    constructor(
        mysqlConfiguration: MySQLConfiguration,
        mysqlAirbyteClient: MySQLAirbyteClient,
    ) : this(mysqlConfiguration, MySQLOssChecker(mysqlAirbyteClient, mysqlConfiguration))

    override fun check() {
        if (mysqlConfiguration.tunnelMethod is SshNoTunnelMethod) {
            val sslMode = mysqlConfiguration.sslMode
            require(
                sslMode is SslModeRequired || sslMode is SslModeVerifyCa || sslMode is SslModeVerifyIdentity
            ) {
                "Unsecured connection not allowed. If no SSH Tunnel is set up, please use one of the following SSL modes: required, verify_ca, verify_identity"
            }
        }

        mysqlOssChecker.check()
    }
}
