-- An Idempotency-Key belongs to its source account, as payment APIs scope it (#375). Unique across the whole bank,
-- anybody could spend a key first, the one the standing-order job derives from the order and the date among them.
-- V6 declared the key UNIQUE inline, so PostgreSQL named that constraint transfers_idempotency_key_key
ALTER TABLE transfers DROP CONSTRAINT transfers_idempotency_key_key;

-- Leads with the account, so it is also the index for "this key of this account"
ALTER TABLE transfers
    ADD CONSTRAINT uq_transfers_from_account_key UNIQUE (from_account_id, idempotency_key);
