/*
 * Copyright (c) 2026 Airbyte, Inc., all rights reserved.
 */

package io.airbyte.integrations.destination.outboundapi.tracking

import java.time.LocalDateTime

/** Per (target, stream, record) outcome kept in the tracking table. */
enum class DeliveryStatus(val final: Boolean) {
    /** The target acknowledged it. */
    SUCCESS(true),
    /** The target refused it (bad data / unknown id): re-sent only when the record changes. */
    REJECTED(true),
    /** Not acknowledged yet (network, 5xx, 429, business "try later"): re-sent by the retry pass. */
    RETRY(true),
    /** Still not acknowledged after delivery.max_attempts: needs a person (or a changed record). */
    GAVE_UP(true),
}

data class TrackedState(val status: DeliveryStatus, val hash: String, val attempts: Int)

data class DeliveryRow(
    val target: String,
    val stream: String,
    val recordKey: String,
    val hash: String,
    val status: DeliveryStatus,
    val attempts: Int,
    val httpStatus: Int?,
    val error: String?,
    val receipt: String?,
    val nextRetryAt: LocalDateTime?,
    val itemJson: String?,
    val at: LocalDateTime,
)

data class RetryRow(val target: String, val stream: String, val recordKey: String, val attempts: Int, val itemJson: String?)
