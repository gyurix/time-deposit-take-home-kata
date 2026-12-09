#!/usr/bin/env bash
source "$(dirname "$0")/common.sh"

ensure_jdk
ensure_unzip
docker info >/dev/null 2>&1 || fail "the tests start PostgreSQL in Docker through Testcontainers; install and start Docker first: https://docs.docker.com/engine/install/"
cd "$ROOT/java"
./mvnw verify "$@"
