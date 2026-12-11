#!/usr/bin/env bash
# Compiles and runs each witness against V1 and the refactored V2 class directories under build/.
# Usage: ./analysis/witnesses/run_witnesses.sh   (from WSL, project root or anywhere)
set -uo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
JAVA17="/usr/lib/jvm/java-17-openjdk-amd64/bin"
WIT_DIR="$ROOT_DIR/analysis/witnesses"
OUT="$WIT_DIR/witness_results.txt"
DEPS_JARS=("$ROOT_DIR"/lib/commons-*.jar)
DEPS_CP=$(IFS=':'; echo "${DEPS_JARS[*]}")

# witness_class|source_file|module_id|v2_model
WITNESSES="
org.apache.commons.io.BomSubclassEqualsWitness|BomSubclassEqualsWitness.java|M01|deepseek
org.apache.commons.io.SkipScratchReentrancyWitness|SkipScratchReentrancyWitness.java|M03|deepseek
"

: > "$OUT"
echo "$WITNESSES" | while IFS='|' read -r CLS SRC MOD MODEL; do
  [ -z "$CLS" ] && continue
  for VARIANT in v1 "v2/$MODEL"; do
    TARGET="$ROOT_DIR/build/$MOD/$VARIANT"
    BIN="$(mktemp -d)"
    # Target classes first so they shadow the same classes inside the commons-*.jar
    if "$JAVA17/javac" -d "$BIN" -cp "$TARGET:$DEPS_CP" "$WIT_DIR/org/apache/commons/io/$SRC" 2> "$BIN/compile.log"; then
      RESULT=$("$JAVA17/java" -cp "$BIN:$TARGET:$DEPS_CP" "$CLS" 2>&1 | tail -n 1)
    else
      RESULT="COMPILE_ERROR: $(head -n 3 "$BIN/compile.log" | tr '\n' ' ')"
    fi
    echo "$MOD $VARIANT ${CLS##*.}: $RESULT" | tee -a "$OUT"
    rm -rf "$BIN"
  done
done
