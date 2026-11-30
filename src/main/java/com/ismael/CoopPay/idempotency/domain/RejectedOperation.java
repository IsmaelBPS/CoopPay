package com.ismael.CoopPay.idempotency.domain;

import java.time.Instant;
import java.util.UUID;

public record RejectedOperation(
        UUID id,
        String idempotencyKey,
        UUID accountId,
        String requestHash,
        RejectionType rejectionType,
        String rejectionMessage,
        Instant createdAt
) {
}
