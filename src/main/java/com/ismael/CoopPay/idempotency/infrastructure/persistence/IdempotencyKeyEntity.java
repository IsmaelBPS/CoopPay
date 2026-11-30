package com.ismael.CoopPay.idempotency.infrastructure.persistence;

import java.time.Instant;
import java.util.UUID;

import org.hibernate.annotations.Immutable;

import com.ismael.CoopPay.idempotency.domain.RejectedOperation;
import com.ismael.CoopPay.idempotency.domain.RejectionType;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Immutable
@Table(
    name = "idempotency_keys",
    uniqueConstraints = @UniqueConstraint(
        name = "uk_idempotency_keys_key_account",
        columnNames = {"idempotency_key", "account_id"}
    )
)
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class IdempotencyKeyEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "idempotency_key", nullable = false, length = 100, updatable = false)
    private String idempotencyKey;

    @Column(name = "account_id", nullable = false, updatable = false)
    private UUID accountId;

    @Column(name = "request_hash", nullable = false, length = 64, updatable = false)
    private String requestHash;

    @Enumerated(EnumType.STRING)
    @Column(name = "rejection_type", nullable = false, length = 40, updatable = false)
    private RejectionType rejectionType;

    @Column(name = "rejection_message", nullable = false, length = 255, updatable = false)
    private String rejectionMessage;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public static IdempotencyKeyEntity fromDomain(RejectedOperation o) {
        return new IdempotencyKeyEntity(o.id(), o.idempotencyKey(), o.accountId(), o.requestHash(),
                o.rejectionType(), o.rejectionMessage(), o.createdAt());
    }

    public RejectedOperation toDomain() {
        return new RejectedOperation(id, idempotencyKey, accountId, requestHash, rejectionType,
                rejectionMessage, createdAt);
    }
}
