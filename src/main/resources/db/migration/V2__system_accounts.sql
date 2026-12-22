-- Settlement accounts are the other side of every deposit, so all balances always sum to zero.
INSERT INTO accounts (id, account_number, owner_id, type, currency, balance, version, created_at)
VALUES ('00000000-0000-0000-0000-000000000001', 'SYS-CASH-CAD', NULL, 'SYSTEM', 'CAD', 0, 0, now()),
       ('00000000-0000-0000-0000-000000000002', 'SYS-CASH-USD', NULL, 'SYSTEM', 'USD', 0, 0, now());
