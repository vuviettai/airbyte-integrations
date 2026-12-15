/*
 * Copyright (c) 2026 Airbyte, Inc., all rights reserved.
 */

package io.airbyte.integrations.destination.postgres.write.transform

import io.airbyte.integrations.destination.postgres.spec.ColumnEncryptionConfig
import io.airbyte.integrations.destination.postgres.spec.ColumnEncryptionEnabled

/**
 * Resolves the set of FINAL (post-mapping) column names that should be encrypted for a given
 * stream, per the user's `column_encryption` spec configuration.
 *
 * A rule with a null `namespace` matches the stream name in any namespace. This is deliberately
 * matched against the exact user-configured `stream`/`namespace` strings (case-sensitive) - it is
 * the connector operator's responsibility to reference the same stream identifiers that appear in
 * the connection's catalog.
 */
fun ColumnEncryptionConfig.resolveEncryptedColumns(
    namespace: String?,
    streamName: String,
): Set<String> {
    if (this !is ColumnEncryptionEnabled) return emptySet()
    return encryptedColumns
        .asSequence()
        .filter { it.stream == streamName }
        .filter { it.namespace == null || it.namespace == namespace }
        .map { it.column }
        .toSet()
}
