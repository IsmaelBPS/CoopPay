package com.ismael.CoopPay.idempotency;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.ismael.CoopPay.idempotency.domain.IdempotencyRepository;
import com.ismael.CoopPay.idempotency.domain.RejectedOperation;
import com.ismael.CoopPay.idempotency.domain.RejectionType;
import com.ismael.CoopPay.ledger.domain.LedgerOperationType;
import com.ismael.CoopPay.shared.exception.AccountNotActiveException;
import com.ismael.CoopPay.shared.exception.InsufficientFundsException;
import com.ismael.CoopPay.shared.exception.ResourceConflictException;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

@ExtendWith(MockitoExtension.class)
class IdempotencyServiceTest {

    @Mock
    private IdempotencyRepository repository;

    private final IdempotencyService service() {
        return new IdempotencyService(repository, new SimpleMeterRegistry());
    }

    private static String hash(LedgerOperationType op, UUID account, UUID target, String amount) {
        return IdempotencyService.requestHash(op, account, target, new BigDecimal(amount));
    }

    @Test
    void requestHash_shouldBeStable_andIgnoreTrailingZeros() {
        UUID account = UUID.randomUUID();
        assertThat(hash(LedgerOperationType.WITHDRAWAL, account, null, "10"))
                .isEqualTo(hash(LedgerOperationType.WITHDRAWAL, account, null, "10.00"))
                .hasSize(64);
    }

    @Test
    void requestHash_shouldDiffer_whenOperationAmountOrTargetChange() {
        UUID account = UUID.randomUUID();
        UUID target = UUID.randomUUID();
        String base = hash(LedgerOperationType.TRANSFER, account, target, "10.00");

        assertThat(hash(LedgerOperationType.WITHDRAWAL, account, target, "10.00")).isNotEqualTo(base);
        assertThat(hash(LedgerOperationType.TRANSFER, account, target, "10.01")).isNotEqualTo(base);
        assertThat(hash(LedgerOperationType.TRANSFER, account, UUID.randomUUID(), "10.00")).isNotEqualTo(base);
    }

    @Test
    void replayRejection_shouldDoNothing_whenKeyIsUnknown() {
        UUID account = UUID.randomUUID();
        when(repository.findByIdempotencyKeyAndAccountId("k", account)).thenReturn(Optional.empty());

        service().replayRejection("k", account, "h");
    }

    @Test
    void replayRejection_shouldRethrowSameRejection_whenHashMatches() {
        UUID account = UUID.randomUUID();
        when(repository.findByIdempotencyKeyAndAccountId("k", account)).thenReturn(Optional.of(
                new RejectedOperation(UUID.randomUUID(), "k", account, "h",
                        RejectionType.INSUFFICIENT_FUNDS, "Saldo insuficiente", Instant.now())));

        assertThatThrownBy(() -> service().replayRejection("k", account, "h"))
                .isInstanceOf(InsufficientFundsException.class)
                .hasMessage("Saldo insuficiente");
    }

    @Test
    void replayRejection_shouldThrowConflict_whenHashDiffers() {
        UUID account = UUID.randomUUID();
        when(repository.findByIdempotencyKeyAndAccountId("k", account)).thenReturn(Optional.of(
                new RejectedOperation(UUID.randomUUID(), "k", account, "h1",
                        RejectionType.ACCOUNT_NOT_ACTIVE, "Conta inativa", Instant.now())));

        assertThatThrownBy(() -> service().replayRejection("k", account, "h2"))
                .isInstanceOf(ResourceConflictException.class);
    }

    @Test
    void recordRejection_shouldPersistTypeHashAndMessage() {
        UUID account = UUID.randomUUID();

        service().recordRejection("k", account, "h", new AccountNotActiveException("Conta bloqueada"));

        ArgumentCaptor<RejectedOperation> saved = ArgumentCaptor.forClass(RejectedOperation.class);
        verify(repository).save(saved.capture());
        assertThat(saved.getValue().rejectionType()).isEqualTo(RejectionType.ACCOUNT_NOT_ACTIVE);
        assertThat(saved.getValue().requestHash()).isEqualTo("h");
        assertThat(saved.getValue().rejectionMessage()).isEqualTo("Conta bloqueada");
        assertThat(saved.getValue().accountId()).isEqualTo(account);
    }

    @Test
    void recordRejection_shouldRefuseUnknownExceptionTypes() {
        assertThatThrownBy(() -> service().recordRejection("k", UUID.randomUUID(), "h", new IllegalStateException("x")))
                .isInstanceOf(IllegalArgumentException.class);
        verify(repository, never()).save(any());
    }
}
