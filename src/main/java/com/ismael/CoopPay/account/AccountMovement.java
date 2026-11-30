package com.ismael.CoopPay.account;

import com.ismael.CoopPay.account.domain.Account;
import com.ismael.CoopPay.ledger.domain.LedgerEntry;

/** Resultado de uma movimentação: a conta e o lançamento original (o mesmo em um replay idempotente). */
public record AccountMovement(Account account, LedgerEntry entry) {
}
