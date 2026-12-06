-- Standing orders: a payment the bank makes every month on the same day, as a normal transfer.
-- day_of_month stops at 28 so every month has that day. last_run_on and last_status stay empty until the
-- first run; a cancelled order keeps its row (cancelled_at) so its history is not lost
CREATE TABLE standing_orders (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    account_id   BIGINT        NOT NULL REFERENCES accounts (id),
    to_iban      VARCHAR(24)   NOT NULL,
    amount       NUMERIC(19,2) NOT NULL CHECK (amount > 0),
    description  VARCHAR(255),
    day_of_month SMALLINT      NOT NULL CHECK (day_of_month BETWEEN 1 AND 28),
    next_run_on  DATE          NOT NULL,
    last_run_on  DATE,
    last_status  VARCHAR(10)   CHECK (last_status IN ('PAID', 'FAILED')),
    cancelled_at TIMESTAMPTZ,
    created_at   TIMESTAMPTZ   NOT NULL
);

-- PostgreSQL does not index foreign keys on its own; listing an account's orders needs this one
CREATE INDEX idx_standing_orders_account_id ON standing_orders (account_id);
