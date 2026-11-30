package com.ismael.CoopPay.ledger;

import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.ismael.CoopPay.ledger.domain.LedgerEntry;
import com.ismael.CoopPay.ledger.domain.LedgerEntryType;
import com.ismael.CoopPay.ledger.domain.LedgerOperationType;
import com.ismael.CoopPay.ledger.domain.LedgerRepository;
import com.ismael.CoopPay.shared.exception.ResourceConflictException;
import com.ismael.CoopPay.shared.exception.ResourceNotFoundException;

import io.micrometer.core.instrument.MeterRegistry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
@RequiredArgsConstructor
public class LedgerService {

    private final LedgerRepository ledgerRepository;
    private final MeterRegistry meterRegistry;

    /** Depósito e saque não têm conta de destino. */
    @Transactional
    public LedgerEntry recordEntry(
            UUID transactionId,
            UUID accountId,
            LedgerEntryType entryType,
            LedgerOperationType operationType,
            BigDecimal amount,
            BigDecimal balanceAfter,
            String idempotencyKey,
            String description
    ) {
        return recordEntry(transactionId, accountId, entryType, operationType, amount, balanceAfter,
                idempotencyKey, description, null);
    }

    @Transactional
    public LedgerEntry recordEntry(
            UUID transactionId,
            UUID accountId,
            LedgerEntryType entryType,
            LedgerOperationType operationType,
            BigDecimal amount,
            BigDecimal balanceAfter,
            String idempotencyKey,
            String description,
            UUID targetAccountId
    ) {
        validateEntryInput(transactionId, accountId, entryType, operationType, amount, balanceAfter, idempotencyKey);

        boolean isTransfer = operationType == LedgerOperationType.TRANSFER;
        // Se existir mas não for uma transferência
        if (isTransfer != (targetAccountId != null)) {
            throw new IllegalArgumentException("Conta de destino deve ser informada apenas em transferências");
        }

        LedgerEntry candidate = new LedgerEntry(
                null,
                transactionId,
                accountId,
                entryType,
                operationType,
                amount,
                balanceAfter,
                idempotencyKey,
                description,
                null,
                targetAccountId
        );
        // Insert atômico: quem perde a corrida cai no ramo idempotente em vez de estourar unique violation.
        boolean inserted = ledgerRepository.insertIfAbsent(candidate);
        LedgerEntry saved = ledgerRepository.findByIdempotencyKeyAndAccountId(idempotencyKey, accountId).orElseThrow();

        if (!inserted) {
            assertSamePayload(saved, idempotencyKey, entryType, amount, operationType, targetAccountId);
            meterRegistry.counter(
                    "cooppay.ledger.entries.idempotent_hits",
                    "entry_type", entryType.name(),
                    "operation_type", operationType.name()
            ).increment();
            log.info("Lançamento idempotente reutilizado: entryId={}, transactionId={}, accountId={}, entryType={}",
                    saved.getId(), transactionId, accountId, entryType);
            return saved;
        }

        meterRegistry.counter(
                "cooppay.ledger.entries.recorded",
                "entry_type", entryType.name(),
                "operation_type", operationType.name()
        ).increment();
        log.info("Lançamento registrado: entryId={}, transactionId={}, accountId={}, entryType={}, operationType={}, amount={}",
                saved.getId(), transactionId, accountId, entryType, operationType, amount);
        return saved;
    }

    /** Depósito e saque: replay sem conta de destino. */
    @Transactional(readOnly = true)
    public Optional<LedgerEntry> findReplay(
            String idempotencyKey,
            UUID accountId,
            LedgerEntryType entryType,
            LedgerOperationType operationType,
            BigDecimal amount
    ) {
        return findReplay(idempotencyKey, accountId, entryType, operationType, amount, null);
    }

    /** Lançamento já registrado com a mesma chave; conflito se a chave foi usada com dados diferentes. */
    @Transactional(readOnly = true)
    public Optional<LedgerEntry> findReplay(
            String idempotencyKey,
            UUID accountId,
            LedgerEntryType entryType,
            LedgerOperationType operationType,
            BigDecimal amount,
            UUID targetAccountId
    ) {
        return ledgerRepository.findByIdempotencyKeyAndAccountId(idempotencyKey, accountId)
                .map(saved -> {
                    assertSamePayload(saved, idempotencyKey, entryType, amount, operationType, targetAccountId);
                    return saved;
                });
    }

    @Transactional(readOnly = true)
    public LedgerEntry findById(UUID id) {
        return ledgerRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Lançamento não encontrado: " + id));
    }

    @Transactional(readOnly = true)
    public List<LedgerEntry> findByAccountId(UUID accountId) {
        return ledgerRepository.findByAccountId(accountId);
    }

    @Transactional(readOnly = true)
    public List<LedgerEntry> findByTransactionId(UUID transactionId) {
        return ledgerRepository.findByTransactionId(transactionId);
    }

    /** Mesma chave só é replay se tipo, valor, operação e destino forem iguais. */
    private void assertSamePayload(
            LedgerEntry saved,
            String idempotencyKey,
            LedgerEntryType entryType,
            BigDecimal amount,
            LedgerOperationType operationType,
            UUID targetAccountId
    ) {
        if (saved.getEntryType() != entryType
                || saved.getAmount().compareTo(amount) != 0
                || saved.getOperationType() != operationType
                || !Objects.equals(saved.getTargetAccountId(), targetAccountId)) {
            throw new ResourceConflictException(
                    "Chave de idempotência já utilizada com dados diferentes: " + idempotencyKey);
        }
    }

    private void validateEntryInput(
            UUID transactionId,
            UUID accountId,
            LedgerEntryType entryType,
            LedgerOperationType operationType,
            BigDecimal amount,
            BigDecimal balanceAfter,
            String idempotencyKey
    ) {
        if (transactionId == null) {
            throw new IllegalArgumentException("Transaction ID é obrigatório");
        }
        if (accountId == null) {
            throw new IllegalArgumentException("Account ID é obrigatório");
        }
        if (entryType == null) {
            throw new IllegalArgumentException("Tipo de lançamento é obrigatório");
        }
        if (operationType == null) {
            throw new IllegalArgumentException("Tipo de operação é obrigatório");
        }
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Valor do lançamento deve ser maior que zero");
        }
        if (balanceAfter == null) {
            throw new IllegalArgumentException("Saldo resultante é obrigatório");
        }
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new IllegalArgumentException("Chave de idempotência é obrigatória");
        }
    }
}
