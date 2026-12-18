-- Every event that was applied. A redelivered event (same event_id) is ignored.
CREATE TABLE processed_events
(
    event_id     uuid        PRIMARY KEY,
    processed_at timestamptz NOT NULL
);

-- Latest known status of every order. The status only ever moves forward.
CREATE TABLE order_status
(
    order_id   bigint      PRIMARY KEY,
    status     varchar(20) NOT NULL,
    updated_at timestamptz NOT NULL
);

-- How many of each menu item were ordered in total.
CREATE TABLE item_stats
(
    item_name     varchar(100) PRIMARY KEY,
    quantity_sold bigint       NOT NULL
);
