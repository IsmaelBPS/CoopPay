package com.ismael.CoopPay.idempotency.domain;

import java.util.Optional;
import java.util.UUID;

public interface IdempotencyRepository {

    RejectedOperation save(RejectedOperation operation);

    Optional<RejectedOperation> findByIdempotencyKeyAndAccountId(String idempotencyKey, UUID accountId);
}
