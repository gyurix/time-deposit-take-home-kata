#!/usr/bin/env bash
source "$(dirname "$0")/common.sh"

if [ "${1:-}" = --help ]; then
    echo "Usage: $0 [fixture.json]  (defaults to scripts/fixtures/swagger.json)"
    exit 0
fi
[ "$#" -le 1 ] || fail "usage: $0 [fixture.json]"
fixture=${1:-"$ROOT/scripts/fixtures/swagger.json"}
[ -f "$fixture" ] && [ -r "$fixture" ] || fail "cannot read fixture: $fixture"
command -v psql >/dev/null || fail "install the PostgreSQL client (psql) first"

export PGHOST=${PGHOST:-127.0.0.1} PGPORT=${PGPORT:-$DB_PORT} PGDATABASE=${PGDATABASE:-timedeposits}
export PGUSER=${PGUSER:-$DB_USER} PGCONNECT_TIMEOUT=${PGCONNECT_TIMEOUT:-5}
# Only supply the local demo password for the default target; other targets use libpq credentials.
if [ "$PGHOST:$PGPORT:$PGDATABASE:$PGUSER" = "127.0.0.1:$DB_PORT:timedeposits:$DB_USER" ]; then
    export PGPASSWORD=${PGPASSWORD:-$DB_PASSWORD}
fi

# Encode the input so JSON content can never become SQL or psql commands.
encoded=$(base64 <"$fixture" | tr -d '\r\n')
{
    printf "CREATE TEMP TABLE seed_input AS SELECT convert_from(decode('%s', 'base64'), 'UTF8')::jsonb AS data;\n" "$encoded"
    cat <<'SQL'
LOCK TABLE "timeDeposits" IN SHARE ROW EXCLUSIVE MODE;
DO $seed$
DECLARE
    fixture jsonb := (SELECT data FROM seed_input);
    deposit record;
    deposit_id integer;
    deposit_count integer := 0;
    withdrawal_count integer := 0;
    inserted integer;
BEGIN
    IF EXISTS (SELECT FROM "timeDeposits") THEN
        RAISE EXCEPTION 'database already contains deposits; use an empty local database (run.sh --scratch)';
    END IF;
    IF jsonb_typeof(fixture) <> 'array' THEN
        RAISE EXCEPTION 'fixture must contain a JSON array of deposits';
    END IF;
    IF jsonb_array_length(fixture) = 0 THEN
        RAISE EXCEPTION 'fixture must contain at least one deposit';
    END IF;

    FOR deposit IN
        SELECT * FROM jsonb_to_recordset(fixture)
            AS d("planType" text, "openedDate" date, "lastInterestAppliedDate" date, balance numeric, withdrawals jsonb)
    LOOP
        INSERT INTO "timeDeposits" ("planType", "openedDate", "lastInterestAppliedDate", "balance")
        VALUES (deposit."planType", deposit."openedDate", deposit."lastInterestAppliedDate", deposit.balance)
        RETURNING "id" INTO deposit_id;

        INSERT INTO "withdrawals" ("timeDepositId", "amount", "date")
        SELECT deposit_id, amount, date FROM jsonb_to_recordset(coalesce(deposit.withdrawals, '[]'::jsonb))
            AS w(amount numeric, date date);
        GET DIAGNOSTICS inserted = ROW_COUNT;
        deposit_count := deposit_count + 1;
        withdrawal_count := withdrawal_count + inserted;
    END LOOP;
    RAISE NOTICE 'Loaded % deposits and % withdrawals', deposit_count, withdrawal_count;
END;
$seed$;
SQL
} | psql --no-psqlrc --no-password --quiet --set=ON_ERROR_STOP=1 --single-transaction --file=-
