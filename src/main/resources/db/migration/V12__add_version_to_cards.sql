-- The version of a card, for optimistic locking and the ETag of GET /api/cards/{id}. Hibernate adds 1 on every
-- change, so two changes at the same moment cannot overwrite each other, and a client can ask whether the card
-- changed. Existing cards start at 0
ALTER TABLE cards ADD COLUMN version BIGINT NOT NULL DEFAULT 0;
