WITH "seed"("planType", "openedDate", "lastInterestAppliedDate", "balance") AS (
    VALUES ('basic', CURRENT_DATE - 730, NULL::DATE, 1234567.00),
           ('student', CURRENT_DATE - 270, NULL::DATE, 25000.00),
           ('student', CURRENT_DATE - 900, CURRENT_DATE - 540, 18000.00),
           ('premium', CURRENT_DATE - 540,
            (date_trunc('month', CURRENT_DATE) - INTERVAL '1 day')::DATE, 500000.00),
           ('premium', CURRENT_DATE - 40, NULL::DATE, 75000.00),
           ('basic', CURRENT_DATE - 14, NULL::DATE, 3000.00),
           ('gold', CURRENT_DATE - 365, NULL::DATE, 10000.00)
), "deposits" AS (
    INSERT INTO "timeDeposits" ("planType", "openedDate", "lastInterestAppliedDate", "balance")
    SELECT * FROM "seed"
    WHERE NOT EXISTS (SELECT FROM "timeDeposits")
    RETURNING "id", "openedDate"
)
INSERT INTO "withdrawals" ("timeDepositId", "amount", "date")
SELECT d."id", w."amount", w."date"
FROM "deposits" d
JOIN (VALUES (CURRENT_DATE - 730, 5000.00, CURRENT_DATE - 500),
             (CURRENT_DATE - 730, 1250.50, CURRENT_DATE - 200),
             (CURRENT_DATE - 540, 20000.00, CURRENT_DATE - 100))
    AS w("openedDate", "amount", "date") USING ("openedDate");
