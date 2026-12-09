CREATE TABLE "timeDeposits"
(
    "id"                      INTEGER GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    "planType"                VARCHAR(50)    NOT NULL,
    "openedDate"              DATE           NOT NULL,
    "lastInterestAppliedDate" DATE,
    "balance"                 NUMERIC(19, 2) NOT NULL CHECK ("balance" >= 0)
) WITH (fillfactor = 50);

CREATE TABLE "withdrawals"
(
    "id"            INTEGER GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    "timeDepositId" INTEGER        NOT NULL REFERENCES "timeDeposits" ("id"),
    "amount"        NUMERIC(19, 2) NOT NULL CHECK ("amount" > 0),
    "date"          DATE           NOT NULL
);

CREATE INDEX "withdrawals_timeDepositId_date_id_idx" ON "withdrawals" ("timeDepositId", "date", "id") INCLUDE ("amount");
