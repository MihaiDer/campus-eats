-- At most one receipt per order (order_id is the primary key)
CREATE TABLE receipts
(
    order_id       bigint      PRIMARY KEY REFERENCES orders (id),
    receipt_number varchar(30) NOT NULL UNIQUE,
    content        text        NOT NULL,   -- JSON returned by receipt-function
    created_at     timestamptz NOT NULL
);
