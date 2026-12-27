#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
kotlinc -jvm-target 17 app/src/main/kotlin/es/pana/{Command,SpanishTimeParser,Favorite,VoiceSession,ExecutionPolicy}.kt app/src/test/kotlin/es/pana/Check.kt -include-runtime -d "$out/check.jar"
java -jar "$out/check.jar"
