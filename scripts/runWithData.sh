#!/usr/bin/env bash
source "$(dirname "$0")/common.sh"

ensure_jdk
ensure_unzip
ensure_postgres
build_jar
start_postgres demo fresh
export SPRING_DATASOURCE_URL=$DB_URL
run_jar --spring.profiles.active=demo "$@"
