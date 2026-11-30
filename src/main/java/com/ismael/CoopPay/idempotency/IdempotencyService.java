package com.ismael.CoopPay.idempotency;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.UUID;

import org.springframework.stereotype.Service;

import com.ismael.CoopPay.idempotency.domain.IdempotencyRepository;
import com.ismael.CoopPay.idempotency.domain.RejectedOperation;
import com.ismael.CoopPay.idempotency.domain.RejectionType;
import com.ismael.CoopPay.ledger.domain.LedgerOperationType;
import com.ismael.CoopPay.shared.exception.ResourceConflictException;

import io.micrometer.core.instrument.MeterRegistry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Registro de operações rejeitadas por regra de negócio. Não abre transação própria:
 * participa da transação do chamador, que não deve fazer rollback dessas rejeições.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class IdempotencyService {

    private static final int MAX_MESSAGE_LENGTH = 255;

    private final IdempotencyRepository repository;
    private final MeterRegistry meterRegistry;

    /** Hash do pedido (operação, conta, destino e valor) usado para detectar a mesma chave com dados diferentes. */
    public static String requestHash(LedgerOperationType operation, UUID accountId, UUID targetAccountId, BigDecimal amount) {
        String canonical = operation + "|" + accountId + "|" + targetAccountId + "|" + amount.setScale(2).toPlainString();
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(canonical.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 indisponível", e);
        }
    }

    /** Se a chave já foi rejeitada, relança a mesma rejeição; 409 se o pedido mudou. */
    public void replayRejection(String idempotencyKey, UUID accountId, String requestHash) {
        repository.findByIdempotencyKeyAndAccountId(idempotencyKey, accountId).ifPresent(rejected -> {
            if (!rejected.requestHash().equals(requestHash)) {
                throw new ResourceConflictException(
                        "Chave de idempotência já utilizada com dados diferentes: " + idempotencyKey);
            }
            meterRegistry.counter("cooppay.idempotency.rejection_replays", "type", rejected.rejectionType().name())
                    .increment();
            log.info("Rejeição idempotente reutilizada: key={}, accountId={}, type={}",
                    idempotencyKey, accountId, rejected.rejectionType());
            throw rejected.rejectionType().toException(rejected.rejectionMessage());
        });
    }

    public void recordRejection(String idempotencyKey, UUID accountId, String requestHash, RuntimeException rejection) {
        String message = rejection.getMessage() == null ? "" : rejection.getMessage();
        if (message.length() > MAX_MESSAGE_LENGTH) {
            message = message.substring(0, MAX_MESSAGE_LENGTH);
        }
        repository.save(new RejectedOperation(null, idempotencyKey, accountId, requestHash,
                RejectionType.of(rejection), message, Instant.now()));
        meterRegistry.counter("cooppay.idempotency.rejections_recorded", "type", RejectionType.of(rejection).name())
                .increment();
    }
}
