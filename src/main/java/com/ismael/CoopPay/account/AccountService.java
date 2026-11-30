package com.ismael.CoopPay.account;

import java.math.BigDecimal;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.ismael.CoopPay.account.domain.Account;
import com.ismael.CoopPay.account.domain.AccountRepository;
import com.ismael.CoopPay.associate.AssociateService;
import com.ismael.CoopPay.ledger.LedgerService;
import com.ismael.CoopPay.idempotency.IdempotencyService;
import com.ismael.CoopPay.ledger.domain.LedgerEntry;
import com.ismael.CoopPay.ledger.domain.LedgerEntryType;
import com.ismael.CoopPay.ledger.domain.LedgerOperationType;
import com.ismael.CoopPay.shared.exception.AccountNotActiveException;
import com.ismael.CoopPay.shared.exception.InsufficientFundsException;
import com.ismael.CoopPay.shared.exception.ResourceConflictException;
import com.ismael.CoopPay.shared.exception.ResourceNotFoundException;

import io.micrometer.core.instrument.MeterRegistry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
@RequiredArgsConstructor
public class AccountService {

    private final AccountRepository accountRepository;
    private final MeterRegistry meterRegistry;
    private final IdempotencyService idempotencyService;
    private final AssociateService associateService;
    private final LedgerService ledgerService;

    @Transactional
    public Account open(UUID associateId) {
        associateService.findById(associateId);
        if (accountRepository.existsByAssociateId(associateId)) {
            throw new ResourceConflictException("Associado já possui conta: " + associateId);
        }
        Account saved = accountRepository.save(Account.open(associateId));
        meterRegistry.counter("cooppay.accounts.operations", "action", "opened", "outcome", "success").increment();
        log.info("Conta aberta: accountId={}, associateId={}", saved.getId(), associateId);
        return saved;
    }

    @Transactional(readOnly = true)
    public Account findById(UUID id) {
        return accountRepository.findById(id).orElseThrow(() -> notFound(id));
    }

    @Transactional(noRollbackFor = {InsufficientFundsException.class, AccountNotActiveException.class})
    public AccountMovement deposit(UUID accountId, BigDecimal amount, String idempotencyKey) {
        validateAmount(amount);
        String key = requireIdempotencyKey(idempotencyKey);
        Account account = lock(accountId);
        // Retry com a mesma chave não pode creditar duas vezes.
        String hash = IdempotencyService.requestHash(LedgerOperationType.DEPOSIT, accountId, null, amount);
        idempotencyService.replayRejection(key, accountId, hash);
        var replay = ledgerService.findReplay(key, accountId, LedgerEntryType.CREDIT, LedgerOperationType.DEPOSIT, amount);
        if (replay.isPresent()) {
            return new AccountMovement(account, replay.get());
        }
        recordingRejection(key, accountId, hash, () -> account.credit(amount));
        Account saved = accountRepository.save(account);
        LedgerEntry entry = ledgerService.recordEntry(UUID.randomUUID(), accountId, LedgerEntryType.CREDIT,
                LedgerOperationType.DEPOSIT, amount, saved.getBalance(), key, "Depósito");
        return new AccountMovement(saved, entry);
    }

    @Transactional(noRollbackFor = {InsufficientFundsException.class, AccountNotActiveException.class})
    public AccountMovement withdraw(UUID accountId, BigDecimal amount, String idempotencyKey) {
        validateAmount(amount);
        String key = requireIdempotencyKey(idempotencyKey);
        Account account = lock(accountId);
        String hash = IdempotencyService.requestHash(LedgerOperationType.WITHDRAWAL, accountId, null, amount);
        idempotencyService.replayRejection(key, accountId, hash);
        var replay = ledgerService.findReplay(key, accountId, LedgerEntryType.DEBIT, LedgerOperationType.WITHDRAWAL, amount);
        if (replay.isPresent()) {
            return new AccountMovement(account, replay.get());
        }
        recordingRejection(key, accountId, hash, () -> account.debit(amount));
        Account saved = accountRepository.save(account);
        LedgerEntry entry = ledgerService.recordEntry(UUID.randomUUID(), accountId, LedgerEntryType.DEBIT,
                LedgerOperationType.WITHDRAWAL, amount, saved.getBalance(), key, "Saque");
        return new AccountMovement(saved, entry);
    }

    /** Retorna a conta de origem e o lançamento de débito da transferência. */
    @Transactional(noRollbackFor = {InsufficientFundsException.class, AccountNotActiveException.class})
    public AccountMovement transfer(UUID sourceId, UUID targetId, BigDecimal amount, String idempotencyKey) {
        validateAmount(amount);
        if (sourceId.equals(targetId)) {
            throw new IllegalArgumentException("Conta de origem e destino devem ser diferentes");
        }
        String key = requireIdempotencyKey(idempotencyKey);
        // Ordem determinística de locks evita deadlock em transferências cruzadas (A→B e B→A).
        boolean sourceFirst = sourceId.compareTo(targetId) < 0;
        Account first = lock(sourceFirst ? sourceId : targetId);
        Account second = lock(sourceFirst ? targetId : sourceId);
        Account source = sourceFirst ? first : second;
        Account target = sourceFirst ? second : first;

        String hash = IdempotencyService.requestHash(LedgerOperationType.TRANSFER, sourceId, targetId, amount);
        idempotencyService.replayRejection(key, sourceId, hash);
        var replay = ledgerService.findReplay(key, sourceId, LedgerEntryType.DEBIT, LedgerOperationType.TRANSFER, amount, targetId);
        if (replay.isPresent()) {
            return new AccountMovement(source, replay.get());
        }
        recordingRejection(key, sourceId, hash, () -> {
            source.debit(amount);
            target.credit(amount);
        });
        Account savedSource = accountRepository.save(source);
        Account savedTarget = accountRepository.save(target);
        UUID transactionId = UUID.randomUUID();
        LedgerEntry debit = ledgerService.recordEntry(transactionId, sourceId, LedgerEntryType.DEBIT,
                LedgerOperationType.TRANSFER, amount, savedSource.getBalance(), key, "Transferência enviada", targetId);
        ledgerService.recordEntry(transactionId, targetId, LedgerEntryType.CREDIT,
                LedgerOperationType.TRANSFER, amount, savedTarget.getBalance(), key, "Transferência recebida", sourceId);
        return new AccountMovement(savedSource, debit);
    }

    /**
     * Rejeição de negócio fica gravada junto da chave (retry devolve a mesma rejeição) e a transação confirma
     * mesmo assim: os métodos públicos usam noRollbackFor. Nada foi persistido antes da rejeição.
     */
    private void recordingRejection(String key, UUID accountId, String hash, Runnable mutation) {
        try {
            mutation.run();
        } catch (InsufficientFundsException | AccountNotActiveException e) {
            idempotencyService.recordRejection(key, accountId, hash, e);
            throw e;
        }
    }

    private Account lock(UUID id) {
        return accountRepository.findByIdForUpdate(id).orElseThrow(() -> notFound(id));
    }

    private ResourceNotFoundException notFound(UUID id) {
        return new ResourceNotFoundException("Conta não encontrada: " + id);
    }

    private void validateAmount(BigDecimal amount) {
        if (amount == null || amount.signum() <= 0) {
            throw new IllegalArgumentException("Valor deve ser maior que zero");
        }
        if (amount.scale() > 2) {
            throw new IllegalArgumentException("Valor deve ter no máximo 2 casas decimais");
        }
    }

    private String requireIdempotencyKey(String key) {
        if (key == null || key.isBlank()) {
            throw new IllegalArgumentException("Header Idempotency-Key é obrigatório");
        }
        return key;
    }
}
