#!/usr/bin/env bash
set -euo pipefail

ROOT=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)
TOOLS="$ROOT/.tools"
DOWNLOADS="$TOOLS/downloads"
DB_PORT=54329
DB_URL="jdbc:postgresql://127.0.0.1:$DB_PORT/timedeposits"
DB_USER=timedeposits
DB_PASSWORD=timedeposits

GRAALVM_RELEASE=graal-25.6.5.1
GRAALVM_FILE=graalvm-community-jdk-25i6-25.0.5.1
POSTGRES_VERSION=18.7.0

fail() {
    echo "error: $*" >&2
    exit 1
}

platform() {
    case "$(uname -s)-$(uname -m)" in
        Linux-x86_64) echo linux-x64 ;;
        Linux-aarch64 | Linux-arm64) echo linux-aarch64 ;;
        Darwin-arm64) echo macos-aarch64 ;;
        *) fail "no prebuilt JDK and PostgreSQL for $(uname -s) $(uname -m); install JDK 25 and PostgreSQL 18 yourself" ;;
    esac
}

checksum() {
    if command -v "sha$1sum" >/dev/null; then
        "sha$1sum" "$2" | cut -d' ' -f1
    else
        shasum -a "$1" "$2" | cut -d' ' -f1
    fi
}

download() {
    local url=$1 file=$2 bits=$3 expected=$4
    if [ -f "$file" ] && [ "$(checksum "$bits" "$file")" = "$expected" ]; then
        return
    fi
    command -v curl >/dev/null || fail "curl is needed to download $url"
    mkdir -p "$(dirname "$file")"
    echo "Downloading $url"
    curl -fL --retry 3 --progress-bar -o "$file.part" "$url"
    [ "$(checksum "$bits" "$file.part")" = "$expected" ] || fail "checksum mismatch for $url"
    mv "$file.part" "$file"
}

java_property() {
    "$1" -XshowSettings:properties -version 2>&1 | sed -n "s/^ *$2 = //p"
}

is_jdk_25() {
    [ -x "$1/bin/java" ] && [ -x "$1/bin/jar" ] && [ "$(java_property "$1/bin/java" java.specification.version)" -ge 25 ] 2>/dev/null
}

ensure_jdk() {
    local candidate
    for candidate in "${JAVA_HOME:-}" "$(command -v java >/dev/null && java_property java java.home)"; do
        if [ -n "$candidate" ] && is_jdk_25 "$candidate"; then
            export JAVA_HOME=$candidate
            return
        fi
    done
    local home="$TOOLS/$GRAALVM_FILE"
    if ! is_jdk_25 "$home"; then
        local platform sum
        platform=$(platform)
        case $platform in
            linux-x64) sum=d792848db26f1602f0a5cf2cd9279d9a652d32ab450d891ce616c9ca67e359d0 ;;
            linux-aarch64) sum=d8e6edf0009bb5d70c6a670eb030d36aa804795427306434c0f7f63c01435307 ;;
            macos-aarch64) sum=19ef5175f18fe2a957a5ec4cc3dd263a164e88ae621cf80ee1c715ede72469f0 ;;
        esac
        local archive="$DOWNLOADS/${GRAALVM_FILE}_${platform}_bin.tar.gz"
        download "https://github.com/graalvm/graalvm-ce-builds/releases/download/$GRAALVM_RELEASE/${GRAALVM_FILE}_${platform}_bin.tar.gz" \
            "$archive" 256 "$sum"
        rm -rf "$home" "$home.extract"
        mkdir -p "$home.extract"
        tar -xzf "$archive" -C "$home.extract" --strip-components=1
        if [ -d "$home.extract/Contents/Home" ]; then
            mv "$home.extract/Contents/Home" "$home"
            rm -rf "$home.extract"
        else
            mv "$home.extract" "$home"
        fi
    fi
    export JAVA_HOME=$home
}

ensure_unzip() {
    command -v unzip >/dev/null && return
    mkdir -p "$TOOLS/bin"
    cat >"$TOOLS/bin/unzip" <<'EOF'
#!/usr/bin/env bash
set -euo pipefail
archive= target=.
while [ $# -gt 0 ]; do
    case $1 in
        -q) ;;
        -d) target=$2; shift ;;
        *) archive=$1 ;;
    esac
    shift
done
mkdir -p "$target"
cd "$target"
"$JAVA_HOME/bin/jar" xf "$archive"
find . -path '*/bin/*' -type f -exec chmod +x {} +
EOF
    chmod +x "$TOOLS/bin/unzip"
    export PATH="$TOOLS/bin:$PATH"
}

ensure_postgres() {
    POSTGRES="$TOOLS/postgresql-$POSTGRES_VERSION"
    [ -x "$POSTGRES/bin/postgres" ] && return
    local name sum
    case $(platform) in
        linux-x64)
            name=linux-amd64
            sum=2ba263e297d42fc2486556ff194e258e7f0652dd86dba20161c0225e5a0ae55c1e03e5993a904f40034d40d9f1662149a6366635dd75c8598d5453cb9d1a2ebe ;;
        linux-aarch64)
            name=linux-arm64v8
            sum=a1b945e5081b0b52d1060e5fbafdfad49a6cb32eb3ce5600484559622275ecebbebdb56b18c8bb75c1bcbda04bfeea9b4b67078f352c01c28f486eaad849ad1c ;;
        macos-aarch64)
            name=darwin-arm64v8
            sum=c61efb12dbd9c9f8514a5537f824112a396f5ad632a21e9f4c877cef52487edc48e5f96ccd7b1ba1d8529cda40e92c1f162eefa236be64d87eb73cfba816a560 ;;
    esac
    local artifact="embedded-postgres-binaries-$name"
    local jar="$DOWNLOADS/$artifact-$POSTGRES_VERSION.jar"
    download "https://repo.maven.apache.org/maven2/io/zonky/test/postgres/$artifact/$POSTGRES_VERSION/$artifact-$POSTGRES_VERSION.jar" \
        "$jar" 512 "$sum"
    rm -rf "$POSTGRES" "$POSTGRES.extract"
    mkdir -p "$POSTGRES.extract"
    (cd "$POSTGRES.extract" && "$JAVA_HOME/bin/jar" xf "$jar")
    mkdir -p "$POSTGRES.extract/server"
    tar -xJf "$POSTGRES.extract"/*.txz -C "$POSTGRES.extract/server" || fail "could not unpack PostgreSQL; install xz"
    mv "$POSTGRES.extract/server" "$POSTGRES"
    rm -rf "$POSTGRES.extract"
}

start_postgres() {
    DATA="$TOOLS/data/$1"
    if [ "${2:-}" = fresh ]; then
        if "$POSTGRES/bin/pg_ctl" -D "$DATA" status >/dev/null 2>&1; then
            fail "stop the running database in $DATA before resetting it"
        fi
        rm -rf "$DATA"
    fi
    if "$POSTGRES/bin/pg_ctl" -D "$DATA" status >/dev/null 2>&1; then
        "$POSTGRES/bin/pg_ctl" -D "$DATA" -m fast -w stop >/dev/null
    fi
    if [ ! -f "$DATA/PG_VERSION" ]; then
        local password_file="$TOOLS/data/.password"
        mkdir -p "$TOOLS/data"
        printf '%s\n' "$DB_PASSWORD" >"$password_file"
        "$POSTGRES/bin/initdb" -D "$DATA" -U "$DB_USER" --pwfile="$password_file" --auth=scram-sha-256 -E UTF8 \
            --locale=C >/dev/null
        rm -f "$password_file"
        echo "CREATE DATABASE timedeposits" | "$POSTGRES/bin/postgres" --single -D "$DATA" postgres >/dev/null 2>&1 \
            || fail "could not create the database in $DATA"
    fi
    "$POSTGRES/bin/pg_ctl" -D "$DATA" -l "$TOOLS/data/$1.log" -w \
        -o "-p $DB_PORT -c listen_addresses=127.0.0.1 -c unix_socket_directories=''" start >/dev/null \
        || fail "PostgreSQL did not start, see $TOOLS/data/$1.log"
    trap stop_postgres EXIT
}

stop_postgres() {
    "$POSTGRES/bin/pg_ctl" -D "$DATA" -m fast -w stop >/dev/null 2>&1 || true
}

build_jar() {
    echo "Building the service"
    (cd "$ROOT/java" && ./mvnw -q -DskipTests package)
    JAR=$(ls -t "$ROOT"/java/target/time-deposit-kata-*.jar | head -n 1)
}

run_jar() {
    echo "Swagger UI: http://localhost:8080/swagger-ui/index.html  (Ctrl+C stops the service and its database)"
    "$JAVA_HOME/bin/java" -jar "$JAR" "$@"
}
