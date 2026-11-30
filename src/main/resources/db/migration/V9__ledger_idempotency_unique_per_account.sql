-- A chave de idempotência passa a valer por conta, independentemente do tipo de lançamento:
-- reutilizá-la em outra operação (ex.: depósito e depois saque) é conflito, não nova operação.
ALTER TABLE ledger_entries DROP CONSTRAINT uk_ledger_idempotency_account_entry;
ALTER TABLE ledger_entries ADD CONSTRAINT uk_ledger_idempotency_account UNIQUE (idempotency_key, account_id);
