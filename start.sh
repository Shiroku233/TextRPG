#!/usr/bin/env sh
set -eu
cd "$(dirname "$0")"

JAR=""
for f in TextRPG-*.jar target/TextRPG-*.jar; do
    if [ -f "$f" ]; then
        JAR="$f"
        break
    fi
done

if [ -z "$JAR" ]; then
    echo "找不到 TextRPG-*.jar；开发环境请先运行 ./mvnw package" >&2
    exit 1
fi

exec java -jar "$JAR" "$@"
