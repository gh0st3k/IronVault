-- A deposit or a withdrawal can carry the client's Idempotency-Key (#374), unique per account like the keys of
-- transfers (V13). Movements sent without one keep NULL, and PostgreSQL never takes two NULLs for the same value
ALTER TABLE transactions ADD COLUMN idempotency_key UUID;

ALTER TABLE transactions
    ADD CONSTRAINT uq_transactions_account_key UNIQUE (account_id, idempotency_key);
