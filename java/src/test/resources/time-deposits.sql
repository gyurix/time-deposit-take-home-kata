TRUNCATE "withdrawals", "timeDeposits" RESTART IDENTITY;

INSERT INTO "timeDeposits" ("planType", "openedDate", "lastInterestAppliedDate", "balance")
VALUES ('basic', '2024-01-01', NULL, 1234567.00),
       ('student', '2023-01-01', NULL, 10000.00),
       ('premium', '2024-01-01', NULL, 1234567.00),
       ('premium', '2023-06-01', '2024-02-05', 10000.00);

INSERT INTO "withdrawals" ("timeDepositId", "amount", "date")
VALUES (1, 250.00, '2024-01-20'),
       (1, 100.00, '2024-01-10');
