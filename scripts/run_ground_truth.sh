#!/usr/bin/env bash
# Runs the real upstream Apache Commons test suites against every V1/V2 pair
# to produce an objective ground-truth verdict, independent of the EvoSuite+Daikon
# pipeline being evaluated. Does not touch rawModules/ or refactored/ (the blinded
# workspace) -- all oracle material lives under oracle_private/.
set -uo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
JAVA17="/usr/lib/jvm/java-17-openjdk-amd64/bin"
LIB="$ROOT_DIR/lib"
ORACLE_LIB="$LIB/oracle"
ORACLE="$ROOT_DIR/oracle_private"
SUPPORT_SRC="$ORACLE/support_src"
SUPPORT_CLASSES="$ORACLE/support_classes"
BUILD="$ORACLE/build"
RESULTS_CSV="$ORACLE/ground_truth.csv"
CONSOLE_JAR="$ORACLE_LIB/junit-platform-console-standalone-1.11.4.jar"

mkdir -p "$SUPPORT_CLASSES" "$BUILD"

DEPS_JARS=("$LIB"/commons-*.jar)
DEPS_CP=$(IFS=':'; echo "${DEPS_JARS[*]}")
ORACLE_JARS=("$ORACLE_LIB"/*.jar)
ORACLE_CP=$(IFS=':'; echo "${ORACLE_JARS[*]}")

echo "=== Compiling shared test-support helper classes ==="
"$JAVA17/javac" -d "$SUPPORT_CLASSES" -cp "$DEPS_CP:$ORACLE_CP" \
  "$SUPPORT_SRC"/*.java > "$ORACLE/support_compile.log" 2>&1
if [ $? -ne 0 ]; then
  echo "ERROR: support classes failed to compile. See $ORACLE/support_compile.log"
  exit 1
fi
echo "OK"

# verdict here is absolute (1 = at least one upstream test failed). Some V1s already
# fail tests (missing resource files etc.), so regressions must be judged against V1:
# see analysis/oracle_vs_pipeline.py.
echo "module_id,project,variant,target_class,oracle_test_fqn,compiles,tests_found,tests_passed,tests_failed,verdict,notes" > "$RESULTS_CSV"

run_one() {
  local MOD_ID="$1" PROJECT="$2" VARIANT="$3" TARGET_CLASS="$4" TEST_FQN="$5" TARGET_BIN="$6"
  local TEST_SIMPLE="${TEST_FQN##*.}"
  local TEST_SRC_FILE
  TEST_SRC_FILE=$(find "$ORACLE/tests" -name "${TEST_SIMPLE}.java" | head -n1)
  local OUT_CLASSES="$BUILD/$MOD_ID/$VARIANT"
  mkdir -p "$OUT_CLASSES"
  local COMPILE_CP="$TARGET_BIN:$DEPS_CP:$SUPPORT_CLASSES:$ORACLE_CP"
  local COMPILE_LOG="$BUILD/$MOD_ID/${VARIANT}_compile.log"
  local RUN_LOG="$BUILD/$MOD_ID/${VARIANT}_run.log"

  if [ ! -d "$TARGET_BIN" ] || [ -z "$(find "$TARGET_BIN" -name '*.class' 2>/dev/null)" ]; then
    echo "$MOD_ID,$PROJECT,$VARIANT,$TARGET_CLASS,$TEST_FQN,NO,NA,NA,NA,ERROR,target_not_compiled" >> "$RESULTS_CSV"
    return
  fi

  "$JAVA17/javac" -d "$OUT_CLASSES" -cp "$COMPILE_CP" "$TEST_SRC_FILE" > "$COMPILE_LOG" 2>&1
  if [ $? -ne 0 ]; then
    echo "$MOD_ID,$PROJECT,$VARIANT,$TARGET_CLASS,$TEST_FQN,NO,NA,NA,NA,ERROR,oracle_test_compile_failed" >> "$RESULTS_CSV"
    return
  fi

  local RUN_CP="$OUT_CLASSES:$COMPILE_CP"
  timeout --foreground -k 5s 90s "$JAVA17/java" -cp "$RUN_CP" org.junit.platform.console.ConsoleLauncher \
    --disable-banner --details=summary --select-class "$TEST_FQN" > "$RUN_LOG" 2>&1

  local FOUND PASSED FAILED VERDICT NOTES
  FOUND=$(grep -oE "[0-9]+ tests found" "$RUN_LOG" | grep -oE "^[0-9]+" || echo "")
  PASSED=$(grep -oE "[0-9]+ tests successful" "$RUN_LOG" | grep -oE "^[0-9]+" || echo "")
  FAILED=$(grep -oE "[0-9]+ tests failed" "$RUN_LOG" | grep -oE "^[0-9]+" || echo "")
  [ -z "$FOUND" ] && FOUND=0
  [ -z "$PASSED" ] && PASSED=0
  [ -z "$FAILED" ] && FAILED=0
  NOTES="ok"
  if ! grep -q "tests successful" "$RUN_LOG" 2>/dev/null; then
    NOTES="no_summary_found_check_log"
  fi
  VERDICT=0
  if [ "$FAILED" -gt 0 ]; then VERDICT=1; fi
  echo "$MOD_ID,$PROJECT,$VARIANT,$TARGET_CLASS,$TEST_FQN,yes,$FOUND,$PASSED,$FAILED,$VERDICT,$NOTES" >> "$RESULTS_CSV"
}

# module_id|project|target_class|test_fqn
MODULES="
M01|commons.io|org.apache.commons.io.ByteOrderMark|org.apache.commons.io.ByteOrderMarkTest
M02|commons.io|org.apache.commons.io.input.CharSequenceInputStream|org.apache.commons.io.input.CharSequenceInputStreamTest
M03|commons.io|org.apache.commons.io.IOUtils|org.apache.commons.io.IOUtilsTest
M04|commons.io|org.apache.commons.io.input.ObservableInputStream|org.apache.commons.io.input.ObservableInputStreamTest
M05|commons.io|org.apache.commons.io.output.ThresholdingOutputStream|org.apache.commons.io.output.ThresholdingOutputStreamTest
M06|commons.io|org.apache.commons.io.input.WindowsLineEndingInputStream|org.apache.commons.io.input.WindowsLineEndingInputStreamTest
M07|commons.lang3|org.apache.commons.lang3.time.DurationFormatUtils|org.apache.commons.lang3.time.DurationFormatUtilsTest
M08|commons.lang3|org.apache.commons.lang3.builder.EqualsBuilder|org.apache.commons.lang3.builder.EqualsBuilderTest
M09|commons.lang3|org.apache.commons.lang3.time.FastDateParser|org.apache.commons.lang3.time.FastDateParserTest
M10|commons.lang3|org.apache.commons.lang3.math.Fraction|org.apache.commons.lang3.math.FractionTest
M11|commons.lang3|org.apache.commons.lang3.math.NumberUtils|org.apache.commons.lang3.math.NumberUtilsTest
M12|commons.lang3|org.apache.commons.lang3.text.StrBuilder|org.apache.commons.lang3.text.StrBuilderTest
"

MODELS="chatGPT claude deepseek gemini"

echo "$MODULES" | while IFS='|' read -r MOD_ID PROJECT TARGET_CLASS TEST_FQN; do
  [ -z "$MOD_ID" ] && continue
  echo "=== $MOD_ID ($TARGET_CLASS) ==="

  echo "  v1..."
  run_one "$MOD_ID" "$PROJECT" "v1" "$TARGET_CLASS" "$TEST_FQN" "$ROOT_DIR/build/$MOD_ID/v1"

  for MODEL in $MODELS; do
    echo "  v2/$MODEL..."
    run_one "$MOD_ID" "$PROJECT" "v2_$MODEL" "$TARGET_CLASS" "$TEST_FQN" "$ROOT_DIR/build/$MOD_ID/v2/$MODEL"
  done
done

echo "=== Done. Results in $RESULTS_CSV ==="
