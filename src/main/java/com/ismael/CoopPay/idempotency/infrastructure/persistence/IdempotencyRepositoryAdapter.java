package com.ismael.CoopPay.idempotency.infrastructure.persistence;

import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Repository;

import com.ismael.CoopPay.idempotency.domain.IdempotencyRepository;
import com.ismael.CoopPay.idempotency.domain.RejectedOperation;

import lombok.RequiredArgsConstructor;

@Repository
@RequiredArgsConstructor
public class IdempotencyRepositoryAdapter implements IdempotencyRepository {

    private final IdempotencyKeyJPARepository jpaRepository;

    @Override
    public RejectedOperation save(RejectedOperation operation) {
        return jpaRepository.save(IdempotencyKeyEntity.fromDomain(operation)).toDomain();
    }

    @Override
    public Optional<RejectedOperation> findByIdempotencyKeyAndAccountId(String idempotencyKey, UUID accountId) {
        return jpaRepository.findByIdempotencyKeyAndAccountId(idempotencyKey, accountId)
                .map(IdempotencyKeyEntity::toDomain);
    }
}
