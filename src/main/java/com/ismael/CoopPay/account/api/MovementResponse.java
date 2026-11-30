package com.ismael.CoopPay.account.api;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.ismael.CoopPay.account.AccountMovement;
import com.ismael.CoopPay.account.domain.AccountStatus;

import io.swagger.v3.oas.annotations.media.Schema;

/** Superset de {@link AccountResponse}; {@code balance} é o saldo logo após a operação, também em replays. */
public record MovementResponse(
        UUID id,
        UUID associateId,
        @Schema(description = "Saldo da conta logo após a operação (estável em retries com a mesma chave)")
        BigDecimal balance,
        AccountStatus status,
        Instant createdAt,
        Instant updatedAt,
        @Schema(description = "Transação do ledger que registrou a operação") UUID transactionId,
        @Schema(description = "Valor movimentado") BigDecimal amount
) {
    public static MovementResponse from(AccountMovement m) {
        var a = m.account();
        var e = m.entry();
        return new MovementResponse(a.getId(), a.getAssociateId(), e.getBalanceAfter(), a.getStatus(),
                a.getCreatedAt(), a.getUpdatedAt(), e.getTransactionId(), e.getAmount());
    }
}
