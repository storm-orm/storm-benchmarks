#!/usr/bin/env bash
#
# Writes statements/<library>.sql: the SQL that one call of every workload sends, as PostgreSQL logged it. The site
# shows these files next to the code. Takes about a minute; run it again when a workload or a library changes.
#
# Usage:
#   scripts/statements.sh [Gradle arguments]

set -euo pipefail
cd "$(dirname "$0")/.."

LIBRARIES=(jdbc storm hibernate jooq exposed exposed-dao ktorm jimmer)
IMAGE="${BENCH_PG_IMAGE:-postgres:17-alpine}"
CONTAINER="bench-statements-$$"
WORK="$(mktemp -d)"
trap 'docker rm -f "$CONTAINER" > /dev/null 2>&1 || true; rm -rf "$WORK"' EXIT

docker run -d --name "$CONTAINER" \
    -e POSTGRES_DB=bench -e POSTGRES_USER=bench -e POSTGRES_PASSWORD=bench \
    --tmpfs /var/lib/postgresql/data \
    -p 127.0.0.1::5432 \
    "$IMAGE" \
    postgres -c log_statement=all -c log_line_prefix= -c fsync=off -c synchronous_commit=off > /dev/null
PORT=$(docker port "$CONTAINER" 5432 | head -1 | cut -d: -f2)
# The image starts a server without a port of its own first, to set up the database.
until docker exec "$CONTAINER" pg_isready -h 127.0.0.1 -U bench -q 2> /dev/null; do sleep 0.5; done

./gradlew -q -I scripts/classpath.init.gradle printBenchmarkClasspath "$@" > "$WORK/classpaths"
for library in "${LIBRARIES[@]}"; do
    source=$(ls "bench-$library"/src/jmh/*/st/orm/benchmarks/*/*Benchmark.*)
    class=$(echo "$source" | sed -E 's#.*/src/jmh/[a-z]+/##; s#\.[a-z]+$##; s#/#.#g')
    classpath=$(sed -n "s/^bench-$library=//p" "$WORK/classpaths")
    "${JAVA_HOME:+$JAVA_HOME/bin/}java" -Dbench.jdbc.url="jdbc:postgresql://127.0.0.1:$PORT/bench" \
        -cp "$classpath" scripts/Statements.java "$library" "$class" > "$WORK/output" 2>&1 \
        || { cat "$WORK/output"; exit 1; }
done
docker logs "$CONTAINER" > "$WORK/log" 2>&1
python3 scripts/statements.py "$WORK/log" statements
