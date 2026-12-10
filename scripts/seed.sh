#!/usr/bin/env bash
source "$(dirname "$0")/common.sh"

fixtures="$ROOT/scripts/fixtures"
[ "$#" -le 1 ] || fail "usage: $0 [--help | --list | profile | path/to/file.json]"
case "${1-swagger}" in
    --help)
        echo "Usage: $0 [--help | --list | profile | path/to/file.json]"
        echo "Profiles are filenames without .json in scripts/fixtures/ (default: swagger)."
        exit 0 ;;
    --list)
        for file in "$fixtures"/*.json; do
            [ -f "$file" ] || continue
            name=${file##*/}
            printf '%s\n' "${name%.json}"
        done
        exit 0 ;;
    -*|'') fail "expected a profile or fixture path; see --help" ;;
    */*|*.json) fixture=$1 ;;
    *)
        fixture="$fixtures/${1-swagger}.json"
        [ -f "$fixture" ] || fail "unknown profile: $1 (see --list)" ;;
esac
[ -f "$fixture" ] && [ -r "$fixture" ] || fail "cannot read fixture: $fixture"
command -v psql >/dev/null || fail "install the PostgreSQL client (psql) first"

export PGCONNECT_TIMEOUT=${PGCONNECT_TIMEOUT:-5}
if [ -z "${PGSERVICE:-}" ]; then
    export PGHOST=${PGHOST:-127.0.0.1} PGPORT=${PGPORT:-$DB_PORT} PGDATABASE=${PGDATABASE:-timedeposits}
    export PGUSER=${PGUSER:-$DB_USER}
    if [ "$PGHOST:$PGPORT:$PGDATABASE:$PGUSER" = "127.0.0.1:$DB_PORT:timedeposits:$DB_USER" ] &&
       [ -z "${PGHOSTADDR:-}${PGPASSWORD+x}${PGPASSFILE+x}" ] && [ ! -r "${HOME:-}/.pgpass" ]; then
        export PGPASSWORD=$DB_PASSWORD
    fi
fi

# Encode the input so JSON content can never become SQL or psql commands.
encoded=$(base64 <"$fixture" | tr -d '\r\n')
{
    printf "BEGIN;\nSET LOCAL lock_timeout = '5s';\nSET LOCAL search_path = pg_catalog, public;\n"
    printf "CREATE TEMP TABLE seed_input ON COMMIT DROP AS SELECT convert_from(decode('%s', 'base64'), 'UTF8') AS data;\n" "$encoded"
    cat <<'SQL'
LOCK TABLE public."timeDeposits" IN SHARE ROW EXCLUSIVE MODE;
DO $seed$
DECLARE
    input text := (SELECT data FROM pg_temp.seed_input);
    deposit jsonb;
    withdrawal jsonb;
    deposit_no bigint;
    withdrawal_no bigint;
    deposit_id integer;
    opened date;
    last_credit date;
    withdrawn date;
    money_pattern constant text := '^[0-9]{1,17}(\.[0-9]{1,2})?$';
    date_pattern constant text := '^[0-9]{4}-[0-9]{2}-[0-9]{2}$';
BEGIN
    IF EXISTS (SELECT FROM public."timeDeposits") THEN
        RAISE EXCEPTION 'database already contains deposits; use an empty local database (run.sh --scratch)';
    END IF;
    IF input IS NOT JSON ARRAY WITH UNIQUE KEYS THEN
        RAISE EXCEPTION 'fixture must be a JSON array with no duplicate keys';
    END IF;
    IF jsonb_array_length(input::jsonb) = 0 THEN
        RAISE EXCEPTION 'fixture must contain at least one deposit';
    END IF;

    FOR deposit, deposit_no IN SELECT * FROM jsonb_array_elements(input::jsonb) WITH ORDINALITY
    LOOP
        IF jsonb_typeof(deposit) <> 'object' THEN
            RAISE EXCEPTION 'deposit % must be an object', deposit_no;
        END IF;
        IF deposit - ARRAY['planType','openedDate','lastInterestAppliedDate','balance','withdrawals'] <> '{}'::jsonb THEN
            RAISE EXCEPTION 'deposit % has an unknown field', deposit_no;
        END IF;
        IF jsonb_typeof(deposit->'planType') IS DISTINCT FROM 'string'
           OR length(deposit->>'planType') > 50 OR deposit->>'planType' !~ '[^[:space:]]' THEN
            RAISE EXCEPTION 'deposit %: planType must be nonblank text (up to 50 characters)', deposit_no;
        END IF;
        IF NOT coalesce(deposit->>'balance' ~ money_pattern, false) THEN
            RAISE EXCEPTION 'deposit %: balance must be nonnegative and fit NUMERIC(19,2) without rounding', deposit_no;
        END IF;
        IF NOT coalesce(deposit->>'openedDate' ~ date_pattern AND pg_input_is_valid(deposit->>'openedDate', 'date'), false) THEN
            RAISE EXCEPTION 'deposit %: openedDate must be a valid YYYY-MM-DD date', deposit_no;
        END IF;
        opened := (deposit->>'openedDate')::date;
        IF deposit->>'lastInterestAppliedDate' IS NOT NULL AND
           NOT (deposit->>'lastInterestAppliedDate' ~ date_pattern AND pg_input_is_valid(deposit->>'lastInterestAppliedDate', 'date')) THEN
            RAISE EXCEPTION 'deposit %: lastInterestAppliedDate must be null or a valid YYYY-MM-DD date', deposit_no;
        END IF;
        last_credit := (deposit->>'lastInterestAppliedDate')::date;
        IF last_credit < opened THEN
            RAISE EXCEPTION 'deposit %: lastInterestAppliedDate precedes openedDate', deposit_no;
        END IF;
        IF coalesce(jsonb_typeof(deposit->'withdrawals'), 'null') NOT IN ('array', 'null') THEN
            RAISE EXCEPTION 'deposit %: withdrawals must be an array or null', deposit_no;
        END IF;

        INSERT INTO public."timeDeposits" ("planType", "openedDate", "lastInterestAppliedDate", "balance")
        VALUES (deposit->>'planType', opened, last_credit, (deposit->>'balance')::numeric)
        RETURNING "id" INTO deposit_id;

        FOR withdrawal, withdrawal_no IN
            SELECT * FROM jsonb_array_elements(coalesce(nullif(deposit->'withdrawals', 'null'::jsonb), '[]'::jsonb))
                WITH ORDINALITY
        LOOP
            IF jsonb_typeof(withdrawal) <> 'object' THEN
                RAISE EXCEPTION 'deposit %, withdrawal % must be an object', deposit_no, withdrawal_no;
            END IF;
            IF withdrawal - ARRAY['amount','date'] <> '{}'::jsonb THEN
                RAISE EXCEPTION 'deposit %, withdrawal % has an unknown field', deposit_no, withdrawal_no;
            END IF;
            IF NOT coalesce(withdrawal->>'amount' ~ money_pattern, false) THEN
                RAISE EXCEPTION 'deposit %, withdrawal %: amount must fit NUMERIC(19,2) without rounding', deposit_no, withdrawal_no;
            END IF;
            IF (withdrawal->>'amount')::numeric <= 0 THEN
                RAISE EXCEPTION 'deposit %, withdrawal %: amount must be positive', deposit_no, withdrawal_no;
            END IF;
            IF NOT coalesce(withdrawal->>'date' ~ date_pattern AND pg_input_is_valid(withdrawal->>'date', 'date'), false) THEN
                RAISE EXCEPTION 'deposit %, withdrawal %: date must be a valid YYYY-MM-DD date', deposit_no, withdrawal_no;
            END IF;
            withdrawn := (withdrawal->>'date')::date;
            IF withdrawn < opened THEN
                RAISE EXCEPTION 'deposit %, withdrawal %: date precedes openedDate', deposit_no, withdrawal_no;
            END IF;
            INSERT INTO public."withdrawals" ("timeDepositId", "amount", "date")
            VALUES (deposit_id, (withdrawal->>'amount')::numeric, withdrawn);
        END LOOP;
    END LOOP;
END;
$seed$;
SELECT count(*) AS deposits, (SELECT count(*) FROM public."withdrawals") AS withdrawals FROM public."timeDeposits"
\gset
COMMIT;
\echo Loaded :deposits deposits and :withdrawals withdrawals
SQL
} | psql --no-psqlrc --no-password --quiet --set=ON_ERROR_STOP=1 --file=-
