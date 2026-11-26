-- Stores each booked core transaction, once per client transaction reference.
-- The first call decides the result. Later calls with the same reference read this row.
-- The table keeps no account numbers.

CREATE TABLE simulator_core_transaction
(
    client_transaction_ref UUID         NOT NULL,
    host_transaction_id    VARCHAR(64)  NOT NULL,
    transaction_status     VARCHAR(16)  NOT NULL,
    transaction_amount     BIGINT       NOT NULL,
    currency_code          VARCHAR(3)   NOT NULL,
    booked_at              TIMESTAMPTZ  NOT NULL,

    CONSTRAINT pk_simulator_core_transaction
        PRIMARY KEY (client_transaction_ref),
    CONSTRAINT uq_simulator_core_transaction_host_transaction_id
        UNIQUE (host_transaction_id),
    CONSTRAINT ck_simulator_core_transaction_status
        CHECK (transaction_status = 'BOOKED'),
    CONSTRAINT ck_simulator_core_transaction_amount
        CHECK (transaction_amount > 0),
    CONSTRAINT ck_simulator_core_transaction_currency_code
        CHECK (currency_code = '704')
);

COMMENT ON TABLE simulator_core_transaction IS
    'One booked core transaction for each client transaction reference.';
COMMENT ON COLUMN simulator_core_transaction.client_transaction_ref IS
    'Transfer reference sent by the caller. The primary key makes the transaction unique.';
COMMENT ON COLUMN simulator_core_transaction.host_transaction_id IS
    'Transaction ID made by the Simulator. Two transactions never share it.';
COMMENT ON COLUMN simulator_core_transaction.currency_code IS
    'Numeric ISO 4217 code. 704 is VND.';
