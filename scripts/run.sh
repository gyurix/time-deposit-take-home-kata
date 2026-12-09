#!/usr/bin/env bash
source "$(dirname "$0")/common.sh"

ensure_jdk
ensure_unzip
ensure_postgres
build_jar
start_postgres app
export SPRING_DATASOURCE_URL=$DB_URL SPRING_DATASOURCE_USERNAME=$DB_USER SPRING_DATASOURCE_PASSWORD=$DB_PASSWORD
export TIME_DEPOSITS_API_DOCUMENTATION=true
run_jar "$@"
