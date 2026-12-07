-- Card payments: what a card paid, where and when. The money itself is a CARD_PAYMENT movement in transactions,
-- one per payment (transaction_id is unique); this table adds the card and the merchant to it
CREATE TABLE card_payments (
    id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    card_id        BIGINT        NOT NULL REFERENCES cards (id),
    transaction_id BIGINT        NOT NULL UNIQUE REFERENCES transactions (id),
    amount         NUMERIC(19,2) NOT NULL CHECK (amount > 0),
    merchant       VARCHAR(100)  NOT NULL,
    created_at     TIMESTAMPTZ   NOT NULL
);

-- The daily limit adds up what a card paid since the start of the day: this index finds those rows directly
CREATE INDEX idx_card_payments_card_id_created_at ON card_payments (card_id, created_at);
