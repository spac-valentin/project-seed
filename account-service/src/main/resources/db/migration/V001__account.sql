CREATE TABLE account
(
    id                     UUID PRIMARY KEY,
    customer_id            VARCHAR(64)   NOT NULL,
    currency               VARCHAR(3)    NOT NULL,
    display_name           VARCHAR(255)  NOT NULL,
    status                 VARCHAR(16)   NOT NULL,
    balance_minor          BIGINT        NOT NULL DEFAULT 0,
    overdraft_limit_minor  BIGINT        NOT NULL DEFAULT 0,
    next_event_seq         BIGINT        NOT NULL DEFAULT 1,
    opened_at              TIMESTAMPTZ   NOT NULL,
    closed_at              TIMESTAMPTZ   NULL,
    version                BIGINT        NOT NULL DEFAULT 0
);

CREATE INDEX idx_account_customer_id ON account (customer_id);
