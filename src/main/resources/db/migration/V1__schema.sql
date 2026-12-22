CREATE TABLE app_users (
    id            UUID PRIMARY KEY,
    username      VARCHAR(50)  NOT NULL UNIQUE,
    password_hash VARCHAR(100) NOT NULL,
    role          VARCHAR(20)  NOT NULL CHECK (role IN ('CUSTOMER', 'ADMIN')),
    created_at    TIMESTAMPTZ  NOT NULL
);

CREATE TABLE accounts (
    id             UUID PRIMARY KEY,
    account_number VARCHAR(20)   NOT NULL UNIQUE,
    owner_id       UUID          REFERENCES app_users (id),
    type           VARCHAR(20)   NOT NULL CHECK (type IN ('CUSTOMER', 'SYSTEM')),
    currency       VARCHAR(3)    NOT NULL CHECK (currency IN ('CAD', 'USD')),
    balance        NUMERIC(19, 4) NOT NULL DEFAULT 0,
    version        BIGINT        NOT NULL DEFAULT 0,
    created_at     TIMESTAMPTZ   NOT NULL,
    CONSTRAINT customer_balance_not_negative CHECK (type = 'SYSTEM' OR balance >= 0),
    CONSTRAINT customer_has_owner CHECK (type = 'SYSTEM' OR owner_id IS NOT NULL)
);
CREATE INDEX idx_accounts_owner ON accounts (owner_id);

CREATE TABLE ledger_transactions (
    id           UUID PRIMARY KEY,
    type         VARCHAR(20)  NOT NULL CHECK (type IN ('TRANSFER', 'DEPOSIT')),
    description  VARCHAR(140),
    initiated_by UUID         NOT NULL REFERENCES app_users (id),
    created_at   TIMESTAMPTZ  NOT NULL
);

CREATE TABLE ledger_entries (
    id             BIGSERIAL PRIMARY KEY,
    transaction_id UUID           NOT NULL REFERENCES ledger_transactions (id),
    account_id     UUID           NOT NULL REFERENCES accounts (id),
    direction      VARCHAR(6)     NOT NULL CHECK (direction IN ('DEBIT', 'CREDIT')),
    amount         NUMERIC(19, 4) NOT NULL CHECK (amount > 0),
    balance_after  NUMERIC(19, 4) NOT NULL,
    created_at     TIMESTAMPTZ    NOT NULL
);
CREATE INDEX idx_entries_account_created ON ledger_entries (account_id, created_at DESC, id DESC);
CREATE INDEX idx_entries_transaction ON ledger_entries (transaction_id);

CREATE TABLE idempotency_records (
    id             UUID PRIMARY KEY,
    user_id        UUID         NOT NULL REFERENCES app_users (id),
    idem_key       VARCHAR(100) NOT NULL,
    request_hash   VARCHAR(64)  NOT NULL,
    transaction_id UUID         REFERENCES ledger_transactions (id),
    response_body  TEXT,
    created_at     TIMESTAMPTZ  NOT NULL,
    CONSTRAINT uq_idempotency_user_key UNIQUE (user_id, idem_key)
);

CREATE TABLE audit_logs (
    id          BIGSERIAL PRIMARY KEY,
    actor       VARCHAR(100) NOT NULL,
    action      VARCHAR(40)  NOT NULL,
    resource_id VARCHAR(100),
    outcome     VARCHAR(10)  NOT NULL CHECK (outcome IN ('SUCCESS', 'FAILURE')),
    details     VARCHAR(500),
    created_at  TIMESTAMPTZ  NOT NULL
);

-- Double entry is enforced by the database too: checked once, at commit time.
CREATE FUNCTION check_transaction_balanced() RETURNS trigger AS $$
DECLARE
    diff NUMERIC(19, 4);
BEGIN
    SELECT COALESCE(SUM(CASE WHEN direction = 'DEBIT' THEN amount ELSE -amount END), 0)
      INTO diff
      FROM ledger_entries
     WHERE transaction_id = NEW.transaction_id;
    IF diff <> 0 THEN
        RAISE EXCEPTION 'unbalanced transaction %', NEW.transaction_id USING ERRCODE = 'check_violation';
    END IF;
    RETURN NULL;
END;
$$ LANGUAGE plpgsql;

CREATE CONSTRAINT TRIGGER trg_transaction_balanced
    AFTER INSERT ON ledger_entries
    DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW EXECUTE FUNCTION check_transaction_balanced();

-- Ledger history is append-only; corrections are made with new entries.
CREATE FUNCTION reject_entry_change() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'ledger_entries is append-only';
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_entries_append_only
    BEFORE UPDATE OR DELETE ON ledger_entries
    FOR EACH ROW EXECUTE FUNCTION reject_entry_change();
