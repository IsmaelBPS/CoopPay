-- Rejeições de negócio (saldo insuficiente, conta inativa) não geram lançamento no ledger.
-- Guardá-las aqui faz o retry com a mesma chave devolver a mesma rejeição, em vez de reavaliar o estado atual.
-- Sucessos continuam sendo reproduzidos a partir do ledger.
CREATE TABLE idempotency_keys (
    id UUID PRIMARY KEY,
    idempotency_key VARCHAR(100) NOT NULL,
    account_id UUID NOT NULL REFERENCES accounts (id),
    request_hash VARCHAR(64) NOT NULL,
    rejection_type VARCHAR(40) NOT NULL,
    rejection_message VARCHAR(255) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT uk_idempotency_keys_key_account UNIQUE (idempotency_key, account_id)
);
