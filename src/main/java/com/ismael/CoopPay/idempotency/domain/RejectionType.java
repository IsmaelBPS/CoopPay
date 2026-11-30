package com.ismael.CoopPay.idempotency.domain;

import com.ismael.CoopPay.shared.exception.AccountNotActiveException;
import com.ismael.CoopPay.shared.exception.InsufficientFundsException;

/** Rejeições de negócio que ficam gravadas junto da chave de idempotência. */
public enum RejectionType {
    INSUFFICIENT_FUNDS,
    ACCOUNT_NOT_ACTIVE;

    public static RejectionType of(RuntimeException ex) {
        if (ex instanceof InsufficientFundsException) {
            return INSUFFICIENT_FUNDS;
        }
        if (ex instanceof AccountNotActiveException) {
            return ACCOUNT_NOT_ACTIVE;
        }
        throw new IllegalArgumentException("Exceção não registrável como rejeição: " + ex.getClass().getSimpleName());
    }

    public RuntimeException toException(String message) {
        return switch (this) {
            case INSUFFICIENT_FUNDS -> new InsufficientFundsException(message);
            case ACCOUNT_NOT_ACTIVE -> new AccountNotActiveException(message);
        };
    }
}
