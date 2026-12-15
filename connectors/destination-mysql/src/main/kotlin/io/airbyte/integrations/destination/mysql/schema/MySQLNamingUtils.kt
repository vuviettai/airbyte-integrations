/*
 * Copyright (c) 2026 Airbyte, Inc., all rights reserved.
 */

package io.airbyte.integrations.destination.mysql.schema

import io.airbyte.cdk.load.data.Transformations.Companion.toAlphanumericAndUnderscore
import java.util.UUID

/**
 * Transforms a string to be compatible with MySQL table, database, and column names.
 *
 * MySQL identifier rules:
 * - Maximum length is 64 characters
 * - Can contain letters, digits, and underscores (this transformer sticks to that safe subset)
 * - Must not start with a digit
 * - MySQL's own documentation recommends always using lowercase identifiers for maximum
 * portability (identifier case-sensitivity depends on the server's `lower_case_table_names`
 * setting), so this transformer forces lowercase, matching the old typing-deduping MySQL
 * connector's behavior.
 *
 * @return The transformed string suitable for MySQL identifiers.
 */
fun String.toMysqlCompatibleName(): String {
    // 1. Replace any character that is not a letter, a digit, or an underscore with an
    //    underscore, then force lowercase (MySQL identifier portability best practice).
    var transformed = toAlphanumericAndUnderscore(this).lowercase()

    // 2. Ensure the identifier does not start with a digit.
    if (transformed.isNotEmpty() && transformed[0].isDigit()) {
        transformed = "_$transformed"
    }

    // 3. Do not allow empty strings.
    if (transformed.isEmpty()) {
        return "default_name_${UUID.randomUUID()}"
    }

    // 4. Truncate to 64 characters if needed (MySQL identifier limit), keeping a prefix and
    //    suffix plus a hash to reduce collisions between two names that truncate identically.
    if (transformed.length > MAX_MYSQL_IDENTIFIER_LENGTH) {
        val hash = transformed.hashCode().toString().takeLast(8)
        transformed = transformed.take(MAX_MYSQL_IDENTIFIER_LENGTH - 9) + "_" + hash
    }

    return transformed
}

internal const val MAX_MYSQL_IDENTIFIER_LENGTH: Int = 64
