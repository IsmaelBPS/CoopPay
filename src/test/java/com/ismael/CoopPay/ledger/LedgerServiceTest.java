package com.ismael.CoopPay.ledger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import com.ismael.CoopPay.ledger.domain.LedgerEntry;
import com.ismael.CoopPay.ledger.domain.LedgerEntryType;
import com.ismael.CoopPay.ledger.domain.LedgerOperationType;
import com.ismael.CoopPay.ledger.domain.LedgerRepository;
import com.ismael.CoopPay.shared.exception.ResourceConflictException;
import com.ismael.CoopPay.shared.exception.ResourceNotFoundException;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

@ExtendWith(MockitoExtension.class)
class LedgerServiceTest {

    @Mock
    private LedgerRepository ledgerRepository;

    @Spy
    private MeterRegistry meterRegistry = new SimpleMeterRegistry();

    @InjectMocks
    private LedgerService ledgerService;

    @Test
    void recordEntry_shouldSaveAndReturnNewEntry_whenIdempotencyKeyDoesNotExist() {
        UUID generatedId = UUID.randomUUID();
        UUID transactionId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        Instant createdAt = Instant.parse("2026-11-23T14:00:00Z");
        BigDecimal amount = new BigDecimal("0.01");
        BigDecimal balanceAfter = BigDecimal.ZERO;
        String idempotencyKey = "idem-123";
        String description = "Saque mínimo zerando saldo";

        LedgerEntry savedEntry = new LedgerEntry(
                generatedId,
                transactionId,
                accountId,
                LedgerEntryType.DEBIT,
                LedgerOperationType.WITHDRAWAL,
                amount,
                balanceAfter,
                idempotencyKey,
                description,
                createdAt
        );

        when(ledgerRepository.insertIfAbsent(any(LedgerEntry.class))).thenReturn(true);
        when(ledgerRepository.findByIdempotencyKeyAndAccountId(idempotencyKey, accountId)).thenReturn(Optional.of(savedEntry));

        LedgerEntry result = ledgerService.recordEntry(
                transactionId,
                accountId,
                LedgerEntryType.DEBIT,
                LedgerOperationType.WITHDRAWAL,
                amount,
                balanceAfter,
                idempotencyKey,
                description
        );

        assertThat(result).isSameAs(savedEntry);

        ArgumentCaptor<LedgerEntry> captor = ArgumentCaptor.forClass(LedgerEntry.class);
        verify(ledgerRepository).insertIfAbsent(captor.capture());
        LedgerEntry captured = captor.getValue();
        assertThat(captured.getId()).isNull();
        assertThat(captured.getTransactionId()).isEqualTo(transactionId);
        assertThat(captured.getAccountId()).isEqualTo(accountId);
        assertThat(captured.getEntryType()).isEqualTo(LedgerEntryType.DEBIT);
        assertThat(captured.getOperationType()).isEqualTo(LedgerOperationType.WITHDRAWAL);
        assertThat(captured.getAmount()).isEqualByComparingTo("0.01");
        assertThat(captured.getBalanceAfter()).isEqualByComparingTo("0.00");
        assertThat(captured.getIdempotencyKey()).isEqualTo(idempotencyKey);
        assertThat(captured.getDescription()).isEqualTo(description);
        assertThat(captured.getCreatedAt()).isNull();
        assertThat(meterRegistry.counter(
                "cooppay.ledger.entries.recorded",
                "entry_type", "DEBIT",
                "operation_type", "WITHDRAWAL"
        ).count()).isEqualTo(1.0);
    }

    @Test
    void recordEntry_shouldReturnExistingEntry_whenIdempotencyKeyAlreadyExists() {
        UUID transactionId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        String idempotencyKey = "idem-existing";
        LedgerEntry existing = new LedgerEntry(
                UUID.randomUUID(),
                transactionId,
                accountId,
                LedgerEntryType.CREDIT,
                LedgerOperationType.DEPOSIT,
                new BigDecimal("150.00"),
                new BigDecimal("150.00"),
                idempotencyKey,
                "Depósito",
                Instant.now()
        );

        when(ledgerRepository.insertIfAbsent(any(LedgerEntry.class))).thenReturn(false);
        when(ledgerRepository.findByIdempotencyKeyAndAccountId(idempotencyKey, accountId)).thenReturn(Optional.of(existing));

        LedgerEntry result = ledgerService.recordEntry(
                transactionId,
                accountId,
                LedgerEntryType.CREDIT,
                LedgerOperationType.DEPOSIT,
                new BigDecimal("150.00"),
                new BigDecimal("150.00"),
                idempotencyKey,
                "Depósito"
        );

        assertThat(result).isSameAs(existing);
        assertThat(meterRegistry.counter(
                "cooppay.ledger.entries.idempotent_hits",
                "entry_type", "CREDIT",
                "operation_type", "DEPOSIT"
        ).count()).isEqualTo(1.0);
    }

    @Test
    void recordEntry_shouldThrowConflict_whenIdempotencyKeyReusedWithDifferentAmount() {
        UUID accountId = UUID.randomUUID();
        LedgerEntry existing = new LedgerEntry(
                UUID.randomUUID(), UUID.randomUUID(), accountId,
                LedgerEntryType.CREDIT, LedgerOperationType.DEPOSIT,
                new BigDecimal("150.00"), new BigDecimal("150.00"),
                "idem-diff", "Depósito", Instant.now()
        );
        when(ledgerRepository.insertIfAbsent(any(LedgerEntry.class))).thenReturn(false);
        when(ledgerRepository.findByIdempotencyKeyAndAccountId("idem-diff", accountId)).thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> ledgerService.recordEntry(
                UUID.randomUUID(), accountId,
                LedgerEntryType.CREDIT, LedgerOperationType.DEPOSIT,
                new BigDecimal("999.00"), new BigDecimal("999.00"),
                "idem-diff", "Depósito"
        )).isInstanceOf(ResourceConflictException.class);
    }

    @Test
    void recordEntry_shouldThrow_whenTransactionIdIsNull() {
        assertThatThrownBy(() -> ledgerService.recordEntry(
                null,
                UUID.randomUUID(),
                LedgerEntryType.CREDIT,
                LedgerOperationType.DEPOSIT,
                new BigDecimal("10.00"),
                new BigDecimal("10.00"),
                "idem-1",
                "desc"
        ))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Transaction ID é obrigatório");

        verifyNoInteractions(ledgerRepository);
    }

    @Test
    void recordEntry_shouldThrow_whenAccountIdIsNull() {
        assertThatThrownBy(() -> ledgerService.recordEntry(
                UUID.randomUUID(),
                null,
                LedgerEntryType.CREDIT,
                LedgerOperationType.DEPOSIT,
                new BigDecimal("10.00"),
                new BigDecimal("10.00"),
                "idem-1",
                "desc"
        ))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Account ID é obrigatório");

        verifyNoInteractions(ledgerRepository);
    }

    @Test
    void recordEntry_shouldThrow_whenEntryTypeIsNull() {
        assertThatThrownBy(() -> ledgerService.recordEntry(
                UUID.randomUUID(),
                UUID.randomUUID(),
                null,
                LedgerOperationType.DEPOSIT,
                new BigDecimal("10.00"),
                new BigDecimal("10.00"),
                "idem-1",
                "desc"
        ))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Tipo de lançamento é obrigatório");

        verifyNoInteractions(ledgerRepository);
    }

    @Test
    void recordEntry_shouldThrow_whenOperationTypeIsNull() {
        assertThatThrownBy(() -> ledgerService.recordEntry(
                UUID.randomUUID(),
                UUID.randomUUID(),
                LedgerEntryType.CREDIT,
                null,
                new BigDecimal("10.00"),
                new BigDecimal("10.00"),
                "idem-1",
                "desc"
        ))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Tipo de operação é obrigatório");

        verifyNoInteractions(ledgerRepository);
    }

    @Test
    void recordEntry_shouldThrow_whenAmountIsNull() {
        assertThatThrownBy(() -> ledgerService.recordEntry(
                UUID.randomUUID(),
                UUID.randomUUID(),
                LedgerEntryType.CREDIT,
                LedgerOperationType.DEPOSIT,
                null,
                new BigDecimal("10.00"),
                "idem-1",
                "desc"
        ))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Valor do lançamento deve ser maior que zero");

        verifyNoInteractions(ledgerRepository);
    }

    @Test
    void recordEntry_shouldThrow_whenAmountIsZero() {
        assertThatThrownBy(() -> ledgerService.recordEntry(
                UUID.randomUUID(),
                UUID.randomUUID(),
                LedgerEntryType.CREDIT,
                LedgerOperationType.DEPOSIT,
                BigDecimal.ZERO,
                new BigDecimal("10.00"),
                "idem-1",
                "desc"
        ))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Valor do lançamento deve ser maior que zero");

        verifyNoInteractions(ledgerRepository);
    }

    @Test
    void recordEntry_shouldThrow_whenAmountIsNegative() {
        assertThatThrownBy(() -> ledgerService.recordEntry(
                UUID.randomUUID(),
                UUID.randomUUID(),
                LedgerEntryType.CREDIT,
                LedgerOperationType.DEPOSIT,
                new BigDecimal("-0.01"),
                new BigDecimal("10.00"),
                "idem-1",
                "desc"
        ))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Valor do lançamento deve ser maior que zero");

        verifyNoInteractions(ledgerRepository);
    }

    @Test
    void recordEntry_shouldThrow_whenBalanceAfterIsNull() {
        assertThatThrownBy(() -> ledgerService.recordEntry(
                UUID.randomUUID(),
                UUID.randomUUID(),
                LedgerEntryType.CREDIT,
                LedgerOperationType.DEPOSIT,
                new BigDecimal("10.00"),
                null,
                "idem-1",
                "desc"
        ))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Saldo resultante é obrigatório");

        verifyNoInteractions(ledgerRepository);
    }

    @Test
    void recordEntry_shouldThrow_whenIdempotencyKeyIsNull() {
        assertThatThrownBy(() -> ledgerService.recordEntry(
                UUID.randomUUID(),
                UUID.randomUUID(),
                LedgerEntryType.CREDIT,
                LedgerOperationType.DEPOSIT,
                new BigDecimal("10.00"),
                new BigDecimal("10.00"),
                null,
                "desc"
        ))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Chave de idempotência é obrigatória");

        verifyNoInteractions(ledgerRepository);
    }

    @Test
    void recordEntry_shouldThrow_whenIdempotencyKeyIsBlank() {
        assertThatThrownBy(() -> ledgerService.recordEntry(
                UUID.randomUUID(),
                UUID.randomUUID(),
                LedgerEntryType.CREDIT,
                LedgerOperationType.DEPOSIT,
                new BigDecimal("10.00"),
                new BigDecimal("10.00"),
                "   ",
                "desc"
        ))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Chave de idempotência é obrigatória");

        verifyNoInteractions(ledgerRepository);
    }

    @Test
    void findById_shouldReturnEntry_whenFound() {
        UUID id = UUID.randomUUID();
        LedgerEntry expected = new LedgerEntry(
                id,
                UUID.randomUUID(),
                UUID.randomUUID(),
                LedgerEntryType.CREDIT,
                LedgerOperationType.DEPOSIT,
                new BigDecimal("100.00"),
                new BigDecimal("100.00"),
                "idem-find",
                "Depósito",
                Instant.now()
        );
        when(ledgerRepository.findById(id)).thenReturn(Optional.of(expected));

        LedgerEntry result = ledgerService.findById(id);

        assertThat(result).isSameAs(expected);
    }

    @Test
    void findById_shouldThrow_whenNotFound() {
        UUID id = UUID.randomUUID();
        when(ledgerRepository.findById(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> ledgerService.findById(id))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Lançamento não encontrado: " + id);
    }

    @Test
    void findByAccountId_shouldReturnEntriesFromRepository() {
        UUID accountId = UUID.randomUUID();
        LedgerEntry entry = new LedgerEntry(
                UUID.randomUUID(),
                UUID.randomUUID(),
                accountId,
                LedgerEntryType.CREDIT,
                LedgerOperationType.DEPOSIT,
                new BigDecimal("50.00"),
                new BigDecimal("50.00"),
                "idem-acc",
                "Depósito",
                Instant.now()
        );
        when(ledgerRepository.findByAccountId(accountId)).thenReturn(List.of(entry));

        List<LedgerEntry> result = ledgerService.findByAccountId(accountId);

        assertThat(result).containsExactly(entry);
    }

    @Test
    void findByAccountId_shouldReturnEmptyList_whenNoEntriesExist() {
        UUID accountId = UUID.randomUUID();
        when(ledgerRepository.findByAccountId(accountId)).thenReturn(List.of());

        List<LedgerEntry> result = ledgerService.findByAccountId(accountId);

        assertThat(result).isEmpty();
    }

    @Test
    void findByTransactionId_shouldReturnEntriesFromRepository() {
        UUID transactionId = UUID.randomUUID();
        LedgerEntry debit = new LedgerEntry(
                UUID.randomUUID(),
                transactionId,
                UUID.randomUUID(),
                LedgerEntryType.DEBIT,
                LedgerOperationType.TRANSFER,
                new BigDecimal("75.00"),
                new BigDecimal("25.00"),
                "idem-tx",
                "Enviada",
                Instant.now()
        );
        when(ledgerRepository.findByTransactionId(transactionId)).thenReturn(List.of(debit));

        List<LedgerEntry> result = ledgerService.findByTransactionId(transactionId);

        assertThat(result).containsExactly(debit);
    }

    @Test
    void findByTransactionId_shouldReturnEmptyList_whenNoEntriesExist() {
        UUID transactionId = UUID.randomUUID();
        when(ledgerRepository.findByTransactionId(transactionId)).thenReturn(List.of());

        List<LedgerEntry> result = ledgerService.findByTransactionId(transactionId);

        assertThat(result).isEmpty();
    }

    @Test
    void findReplay_shouldThrowConflict_whenSameKeyComesWithDifferentTarget() {
        // Retry de K→B reenviado como K→C não pode virar replay silencioso.
        UUID accountId = UUID.randomUUID();
        LedgerEntry original = new LedgerEntry(
                UUID.randomUUID(), UUID.randomUUID(), accountId,
                LedgerEntryType.DEBIT, LedgerOperationType.TRANSFER,
                new BigDecimal("30.00"), new BigDecimal("70.00"),
                "tr-1", "Transferência enviada", Instant.now(), UUID.randomUUID()
        );
        when(ledgerRepository.findByIdempotencyKeyAndAccountId("tr-1", accountId))
                .thenReturn(Optional.of(original));

        assertThatThrownBy(() -> ledgerService.findReplay("tr-1", accountId, LedgerEntryType.DEBIT,
                LedgerOperationType.TRANSFER, new BigDecimal("30.00"), UUID.randomUUID()))
                .isInstanceOf(ResourceConflictException.class);
    }

    @Test
    void findReplay_shouldReturnEntry_whenSameKeyComesWithSameTarget() {
        UUID accountId = UUID.randomUUID();
        UUID targetId = UUID.randomUUID();
        LedgerEntry original = new LedgerEntry(
                UUID.randomUUID(), UUID.randomUUID(), accountId,
                LedgerEntryType.DEBIT, LedgerOperationType.TRANSFER,
                new BigDecimal("30.00"), new BigDecimal("70.00"),
                "tr-2", "Transferência enviada", Instant.now(), targetId
        );
        when(ledgerRepository.findByIdempotencyKeyAndAccountId("tr-2", accountId))
                .thenReturn(Optional.of(original));

        Optional<LedgerEntry> result = ledgerService.findReplay("tr-2", accountId, LedgerEntryType.DEBIT,
                LedgerOperationType.TRANSFER, new BigDecimal("30.00"), targetId);

        assertThat(result).contains(original);
    }

    @Test
    void findReplay_shouldThrowConflict_whenSameKeyIsReusedWithAnotherEntryType() {
        // Chave usada em depósito (CREDIT) e reaproveitada em saque (DEBIT) na mesma conta não é replay.
        UUID accountId = UUID.randomUUID();
        LedgerEntry original = new LedgerEntry(
                UUID.randomUUID(), UUID.randomUUID(), accountId,
                LedgerEntryType.CREDIT, LedgerOperationType.DEPOSIT,
                new BigDecimal("30.00"), new BigDecimal("30.00"),
                "k-1", "Depósito", Instant.now()
        );
        when(ledgerRepository.findByIdempotencyKeyAndAccountId("k-1", accountId)).thenReturn(Optional.of(original));

        assertThatThrownBy(() -> ledgerService.findReplay("k-1", accountId, LedgerEntryType.DEBIT,
                LedgerOperationType.WITHDRAWAL, new BigDecimal("30.00")))
                .isInstanceOf(ResourceConflictException.class);
    }

    @Test
    void findReplay_shouldThrowConflict_whenTransferIsCheckedWithoutTarget() {
        // Transferência consultada pelo overload sem destino diverge do lançamento gravado, não é replay.
        UUID accountId = UUID.randomUUID();
        LedgerEntry original = new LedgerEntry(
                UUID.randomUUID(), UUID.randomUUID(), accountId,
                LedgerEntryType.DEBIT, LedgerOperationType.TRANSFER,
                new BigDecimal("30.00"), new BigDecimal("70.00"),
                "tr-3", "Transferência enviada", Instant.now(), UUID.randomUUID()
        );
        when(ledgerRepository.findByIdempotencyKeyAndAccountId("tr-3", accountId))
                .thenReturn(Optional.of(original));

        assertThatThrownBy(() -> ledgerService.findReplay("tr-3", accountId, LedgerEntryType.DEBIT,
                LedgerOperationType.TRANSFER, new BigDecimal("30.00")))
                .isInstanceOf(ResourceConflictException.class);
    }

    @Test
    void recordEntry_shouldThrow_whenTransferHasNoTarget() {
        // Caminho de risco: transferência chamando o overload de 8 parâmetros grava destino null.
        assertThatThrownBy(() -> ledgerService.recordEntry(
                UUID.randomUUID(), UUID.randomUUID(),
                LedgerEntryType.DEBIT, LedgerOperationType.TRANSFER,
                new BigDecimal("30.00"), new BigDecimal("70.00"),
                "tr-null", "Transferência enviada"
        )).isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(ledgerRepository);
    }

    @Test
    void recordEntry_shouldThrow_whenDepositHasTarget() {
        assertThatThrownBy(() -> ledgerService.recordEntry(
                UUID.randomUUID(), UUID.randomUUID(),
                LedgerEntryType.CREDIT, LedgerOperationType.DEPOSIT,
                new BigDecimal("10.00"), new BigDecimal("10.00"),
                "dep-target", "Depósito", UUID.randomUUID()
        )).isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(ledgerRepository);
    }
}
