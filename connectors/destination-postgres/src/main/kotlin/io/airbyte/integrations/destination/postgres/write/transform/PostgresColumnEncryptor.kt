/*
 * Copyright (c) 2026 Airbyte, Inc., all rights reserved.
 */

package io.airbyte.integrations.destination.postgres.write.transform

import io.airbyte.cdk.load.data.AirbyteValue
import io.airbyte.cdk.load.data.NullValue
import io.airbyte.cdk.load.data.StringValue
import io.airbyte.cdk.load.data.csv.toCsvValue
import io.airbyte.integrations.destination.postgres.crypto.AesGcmCipher

/**
 * Applies AES-GCM column-level encryption to specific, pre-configured columns of a record,
 * immediately before the record is serialized into the `COPY FROM STDIN` CSV buffer (see
 * [io.airbyte.integrations.destination.postgres.write.load.PostgresInsertBuffer]).
 *
 * One instance is constructed per stream (in
 * [io.airbyte.integrations.destination.postgres.dataflow.PostgresAggregateFactory]) with the
 * resolved set of column names to encrypt for that specific stream.
 *
 * A NULL source value is left as NULL, unencrypted: encrypting "null" leaks nothing meaningful
 * about the data and would just produce an always-non-null, distinguishable ciphertext for "this
 * value was null", which is undesirable.
 */
class PostgresColumnEncryptor(
    private val cipher: AesGcmCipher,
    private val columnsToEncrypt: Set<String>,
) {
    fun encrypt(record: Map<String, AirbyteValue>): Map<String, AirbyteValue> {
        if (columnsToEncrypt.isEmpty()) return record

        var mutated: MutableMap<String, AirbyteValue>? = null
        for (columnName in columnsToEncrypt) {
            val value = record[columnName] ?: continue
            if (value is NullValue) continue

            val plaintext = value.toCsvValue().toString()
            val ciphertext = cipher.encrypt(plaintext)

            if (mutated == null) mutated = record.toMutableMap()
            mutated[columnName] = StringValue(ciphertext)
        }
        return mutated ?: record
    }
}
