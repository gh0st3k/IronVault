-- When the customer was closed; NULL while the customer is active. Closing keeps the row: a bank keeps the
-- records of its former customers
ALTER TABLE customers ADD COLUMN closed_at TIMESTAMPTZ;
