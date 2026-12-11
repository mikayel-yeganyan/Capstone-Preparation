#!/usr/bin/env bash
set -uo pipefail
shopt -s nullglob

# Usage: ./scripts/run_single.sh <module_id> <project> <model> <target_class>
if [ "$#" -lt 4 ]; then
  echo "Usage: $0 <module_id> <project> <model> <target_class>"
  exit 1
fi

# Normalize to canonical uppercase (e.g. "m01" -> "M01") so case variants
# can't create duplicate sibling directories under evosuite_tests/, build/, results/
MOD_ID="$(echo "$1" | tr '[:lower:]' '[:upper:]')"
PROJECT="$2"
MODEL="$3"
TARGET_CLASS="$4"

# Dual-JDK paths
JAVA_8="/usr/lib/jvm/java-8-openjdk-amd64/bin"
JAVA_17="/usr/lib/jvm/java-17-openjdk-amd64/bin"

# Per-step timeout (seconds) for Chicory and Daikon stages
STEP_TIMEOUT=360

# Heap for Daikon inference/checking; override with DAIKON_XMX=6g for large classes (e.g. IOUtils)
DAIKON_XMX="${DAIKON_XMX:-4g}"

# Explains a step's exit status: 124 = our timeout fired, 137 = SIGKILL (timeout -k or the OOM killer)
describe_exit() {
  case "$1" in
    124) echo "timed out after ${STEP_TIMEOUT}s" ;;
    137) echo "was killed (SIGKILL: timeout grace period or out of memory; check dmesg)" ;;
    *)   echo "exited with status $1" ;;
  esac
}

# Resolve project root directory
ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"

# Tool JARs
LIB_DIR="$ROOT_DIR/lib"
DAIKON_JAR="$(find "$LIB_DIR" -name "daikon.jar" | head -n 1)"
if [ -z "$DAIKON_JAR" ]; then
  echo "[$MOD_ID] ERROR: daikon.jar not found anywhere inside $LIB_DIR"
  exit 1
fi

EVOSUITE_JAR="$LIB_DIR/evosuite-1.2.0.jar"
EVOSUITE_RT_JAR="$LIB_DIR/evosuite-standalone-runtime-1.2.0.jar"
JUNIT_JAR="$LIB_DIR/junit-4.13.2.jar"
HAMCREST_JAR="$LIB_DIR/hamcrest-core-1.3.jar"

# Automatically collect any commons-*.jar files placed in lib/
DEPS_JARS=("$LIB_DIR"/commons-*.jar)
DEPS_CP=""
if [ "${#DEPS_JARS[@]}" -gt 0 ]; then
  DEPS_CP=$(IFS=':'; echo "${DEPS_JARS[*]}")
else
  echo "[$MOD_ID] WARNING: No commons-*.jar found in $LIB_DIR. External class dependencies may fail to compile."
fi

# Source files (target class only)
SIMPLE_NAME="${TARGET_CLASS##*.}"
V1_FILE="$ROOT_DIR/rawModules/$PROJECT/${SIMPLE_NAME}.java"
V2_FILE="$ROOT_DIR/refactored/$MODEL/$PROJECT/${SIMPLE_NAME}.java"

if [ ! -f "$V1_FILE" ]; then
  echo "[$MOD_ID] ERROR: V1 source file not found: $V1_FILE"
  exit 1
fi

if [ ! -f "$V2_FILE" ]; then
  echo "[$MOD_ID] ERROR: V2 source file not found: $V2_FILE"
  exit 1
fi

# Working & output directories
V1_BIN="$ROOT_DIR/build/$MOD_ID/v1"
V2_BIN="$ROOT_DIR/build/$MOD_ID/v2/$MODEL"
TEST_SRC="$ROOT_DIR/evosuite_tests/$MOD_ID"
TEST_BIN="$ROOT_DIR/build/$MOD_ID/tests"
EVOSUITE_REPORT_DIR="$TEST_SRC/evosuite-report"
OUT_DIR="$ROOT_DIR/results/$MODEL/$MOD_ID"
SUMMARY="$ROOT_DIR/results/pipeline_summary.csv"

mkdir -p "$V1_BIN" "$V2_BIN" "$TEST_SRC" "$TEST_BIN" "$EVOSUITE_REPORT_DIR" "$OUT_DIR"

# Native Linux temp dir for fast Chicory trace streaming (avoids WSL /mnt/c lock stalls)
TMP_TRACE_DIR="$(mktemp -d "/tmp/daikon_${MOD_ID}_XXXXXX")"

kill_orphaned_jvms() {
  pkill -9 -f "ChicoryPremain" 2>/dev/null || true
  pkill -9 -f "daikon\.Chicory" 2>/dev/null || true
  pkill -9 -f "bytebuddy\.agent\.Attacher" 2>/dev/null || true
}

cleanup() {
  kill_orphaned_jvms
  rm -rf "$TMP_TRACE_DIR"
}
trap cleanup EXIT INT TERM

# Create summary header if running standalone
if [ ! -f "$SUMMARY" ]; then
  echo "module_id,project,model,target_class,branch_coverage,junit_v2_failures,junit_v2_internal,falsified_invariants,verdict,runtime_sec" > "$SUMMARY"
fi

START_TIME=$(date +%s)
echo "=== [$MOD_ID] Starting pipeline for $TARGET_CLASS ($PROJECT / $MODEL) ==="

V1_CP="$V1_BIN${DEPS_CP:+:$DEPS_CP}"
V2_CP="$V2_BIN${DEPS_CP:+:$DEPS_CP}"

# ---------------------------------------------------------
# 1. Compile V1 (Java 8) and V2 (Java 17)
# ---------------------------------------------------------
echo "[$MOD_ID] Step 1/5: Compiling V1 (Java 8) and V2 (Java 17)..."
"$JAVA_8/javac" -g ${DEPS_CP:+-cp "$DEPS_CP"} -d "$V1_BIN" "$V1_FILE" 2> "$OUT_DIR/compile_v1.log"
if [ $? -ne 0 ]; then
  echo "[$MOD_ID] ERROR: V1 failed to compile. See $OUT_DIR/compile_v1.log"
  exit 1
fi

"$JAVA_17/javac" -g ${DEPS_CP:+-cp "$DEPS_CP"} -d "$V2_BIN" "$V2_FILE" 2> "$OUT_DIR/compile_v2.log"
if [ $? -ne 0 ]; then
  END_TIME=$(date +%s)
  RUNTIME_SEC=$((END_TIME - START_TIME))
  echo "[$MOD_ID] ERROR: V2 failed to compile. See $OUT_DIR/compile_v2.log"
  echo "$MOD_ID,$PROJECT,$MODEL,$TARGET_CLASS,NA,COMPILE_FAIL,NA,NA,2,$RUNTIME_SEC" >> "$SUMMARY"
  exit 0
fi

# ---------------------------------------------------------
# 2. EvoSuite 1.2.0 Test Generation (Java 8, on V1 ONLY)
# ---------------------------------------------------------
ES_TEST_FILE="$TEST_SRC/${TARGET_CLASS//./\/}_ESTest.java"
ES_SCAFFOLD_FILE="$TEST_SRC/${TARGET_CLASS//./\/}_ESTest_scaffolding.java"

if [ ! -f "$ES_TEST_FILE" ]; then
  echo "[$MOD_ID] Step 2/5: Generating EvoSuite tests on V1..."
  "$JAVA_8/java" -jar "$EVOSUITE_JAR" \
    -class "$TARGET_CLASS" \
    -projectCP "$V1_CP" \
    -Dsearch_budget=120 \
    -seed=42 \
    -Duse_separate_classloader=false \
    -Dtest_dir="$TEST_SRC" \
    -Dreport_dir="$EVOSUITE_REPORT_DIR" \
    -Doutput_variables="TARGET_CLASS,BranchCoverage,Total_Goals,Covered_Goals" \
    > "$OUT_DIR/evosuite.log" 2>&1
else
  echo "[$MOD_ID] Step 2/5: Reusing existing EvoSuite tests for $TARGET_CLASS"
fi

# Disable separateClassLoader and mockJVMNonDeterminism (prevents Chicory/ByteBuddy agent collisions on Java 17)
if [ -f "$ES_TEST_FILE" ]; then
  sed -i 's/separateClassLoader[[:space:]]*=[[:space:]]*true/separateClassLoader = false/g' "$ES_TEST_FILE"
  sed -i 's/mockJVMNonDeterminism[[:space:]]*=[[:space:]]*true/mockJVMNonDeterminism = false/g' "$ES_TEST_FILE"
fi
if [ -f "$ES_SCAFFOLD_FILE" ]; then
  sed -i 's/SandboxMode\.OFF/SandboxMode.RECOMMENDED/g' "$ES_SCAFFOLD_FILE"
fi

# Extract BranchCoverage from EvoSuite statistics.csv
BRANCH_COV="0.0"
if [ -f "$EVOSUITE_REPORT_DIR/statistics.csv" ]; then
  BRANCH_COV=$(awk -F',' 'NR==2 {print $2}' "$EVOSUITE_REPORT_DIR/statistics.csv")
fi

compile_generated_tests() {
  find "$TEST_SRC" -name "*.java" | sed 's/^/"/; s/$/"/' > "$OUT_DIR/test_sources.txt"
  if [ ! -s "$OUT_DIR/test_sources.txt" ]; then
    echo "[$MOD_ID] ERROR: EvoSuite generated no tests. See $OUT_DIR/evosuite.log"
    return 1
  fi
  "$JAVA_17/javac" -cp "$V1_CP:$EVOSUITE_RT_JAR:$JUNIT_JAR:$HAMCREST_JAR" \
    -d "$TEST_BIN" @"$OUT_DIR/test_sources.txt" 2> "$OUT_DIR/compile_tests.log"
}

echo "[$MOD_ID] Step 2b/5: Compiling generated EvoSuite tests..."
if ! compile_generated_tests; then
  echo "[$MOD_ID] ERROR: Generated tests failed to compile. See $OUT_DIR/compile_tests.log"
  exit 1
fi

ES_TEST_CLASS="${TARGET_CLASS}_ESTest"
PPT_PATTERN="^$(echo "$TARGET_CLASS" | sed 's/\./\\./g')(\.|:::|\$|$)"

# Open all Java 17 modules required by EvoSuite 1.2.0 runtime (inherited by parent and Chicory child JVMs)
J17_OPENS="\
--add-opens=java.desktop/java.awt=ALL-UNNAMED \
--add-opens=java.desktop/javax.swing=ALL-UNNAMED \
--add-opens=java.base/java.lang=ALL-UNNAMED \
--add-opens=java.base/java.lang.reflect=ALL-UNNAMED \
--add-opens=java.base/java.lang.invoke=ALL-UNNAMED \
--add-opens=java.base/java.util=ALL-UNNAMED \
--add-opens=java.base/java.util.concurrent=ALL-UNNAMED \
--add-opens=java.base/java.util.concurrent.atomic=ALL-UNNAMED \
--add-opens=java.base/java.io=ALL-UNNAMED \
--add-opens=java.base/java.nio=ALL-UNNAMED \
--add-opens=java.base/java.nio.file=ALL-UNNAMED \
--add-opens=java.base/java.nio.charset=ALL-UNNAMED \
--add-opens=java.base/java.net=ALL-UNNAMED \
--add-opens=java.base/java.security=ALL-UNNAMED \
--add-opens=java.base/java.time=ALL-UNNAMED \
--add-opens=java.base/java.text=ALL-UNNAMED \
--add-opens=java.base/sun.nio.fs=ALL-UNNAMED \
--add-opens=java.base/sun.security.util=ALL-UNNAMED \
--add-opens=java.logging/java.util.logging=ALL-UNNAMED \
-Djdk.attach.allowAttachSelf=true \
-Djava.security.manager=allow"

run_plain_v1() {
  JDK_JAVA_OPTIONS="$J17_OPENS" \
  timeout --foreground -k 5s 25s "$JAVA_17/java" -Xmx4g \
    -cp "$V1_CP:$TEST_BIN:$EVOSUITE_RT_JAR:$JUNIT_JAR:$HAMCREST_JAR" \
    org.junit.runner.JUnitCore "$ES_TEST_CLASS" \
    > "$OUT_DIR/junit_v1_plain.log" 2>&1
}

# ---------------------------------------------------------
# 3. Pre-check & Daikon 5.9.0 Chicory Tracing (Java 17)
# ---------------------------------------------------------
echo "[$MOD_ID] Step 3a/5: Verifying baseline JUnit V1 execution..."
if ! run_plain_v1; then
  # Automatically @Ignore individual test methods that fail on baseline V1 (e.g., JDK 8->17 differences)
  PRUNED=$(python3 - "$OUT_DIR/junit_v1_plain.log" "$ES_TEST_FILE" << 'EOF'
import re, sys
from pathlib import Path

log_text = Path(sys.argv[1]).read_text(encoding="utf-8", errors="ignore")
test_path = Path(sys.argv[2])
failed = sorted(set(re.findall(r"^\d+\)\s+(test\w+)\(", log_text, flags=re.M)))
if not failed or not test_path.is_file():
    sys.exit(0)

src = test_path.read_text(encoding="utf-8", errors="ignore")
for m in failed:
    pattern = rf"([ \t]*)(public\s+void\s+{re.escape(m)}\s*\()"
    src = re.sub(pattern, r'\1@org.junit.Ignore("V1 baseline failed on J17")\n\1\2', src, count=1)

test_path.write_text(src, encoding="utf-8")
print(" ".join(failed))
EOF
)
  if [ -n "$PRUNED" ]; then
    echo "[$MOD_ID] WARNING: Ignoring V1-incompatible test(s): $PRUNED"
    compile_generated_tests && run_plain_v1
  fi
  PLAIN_EXIT=$?
  if [ $PLAIN_EXIT -ne 0 ]; then
    echo "[$MOD_ID] ERROR: Baseline JUnit V1 failed (exit $PLAIN_EXIT). See $OUT_DIR/junit_v1_plain.log"
    exit 1
  fi
fi

# daikon.jar bundles its own copies of commons-io/commons-lang3 (including the target classes),
# so V1/V2 must come before it on the classpath or Chicory traces Daikon's copy instead.
echo "[$MOD_ID] Step 3b/5: Running Chicory trace on V1 (timeout ${STEP_TIMEOUT}s)..."
PATH="$JAVA_17:$PATH" JDK_JAVA_OPTIONS="$J17_OPENS" \
timeout --foreground -k 5s "${STEP_TIMEOUT}s" "$JAVA_17/java" -Xmx4g \
  -cp "$V1_CP:$TEST_BIN:$DAIKON_JAR:$EVOSUITE_RT_JAR:$JUNIT_JAR:$HAMCREST_JAR" \
  daikon.Chicory \
  --ppt-select-pattern="$PPT_PATTERN" \
  --ppt-omit-pattern="_ESTest" \
  --output-dir="$TMP_TRACE_DIR" \
  --dtrace-file="v1.dtrace.gz" \
  org.junit.runner.JUnitCore "$ES_TEST_CLASS" \
  > "$OUT_DIR/junit_v1.log" 2>&1
CHICORY_V1_EXIT=$?
kill_orphaned_jvms
if [ $CHICORY_V1_EXIT -eq 124 ] || [ $CHICORY_V1_EXIT -eq 137 ]; then
  echo "[$MOD_ID] ERROR: Chicory V1 $(describe_exit $CHICORY_V1_EXIT). See $OUT_DIR/junit_v1.log"
  exit 1
fi

if [ ! -s "$TMP_TRACE_DIR/v1.dtrace.gz" ]; then
  echo "[$MOD_ID] ERROR: Chicory V1 produced no trace file. See $OUT_DIR/junit_v1.log"
  exit 1
fi

echo "[$MOD_ID] Step 3c/5: Running Chicory trace on V2 (timeout ${STEP_TIMEOUT}s)..."
PATH="$JAVA_17:$PATH" JDK_JAVA_OPTIONS="$J17_OPENS" \
timeout --foreground -k 5s "${STEP_TIMEOUT}s" "$JAVA_17/java" -Xmx4g \
  -cp "$V2_CP:$TEST_BIN:$DAIKON_JAR:$EVOSUITE_RT_JAR:$JUNIT_JAR:$HAMCREST_JAR" \
  daikon.Chicory \
  --ppt-select-pattern="$PPT_PATTERN" \
  --ppt-omit-pattern="_ESTest" \
  --output-dir="$TMP_TRACE_DIR" \
  --dtrace-file="v2.dtrace.gz" \
  org.junit.runner.JUnitCore "$ES_TEST_CLASS" \
  > "$OUT_DIR/junit_v2.log" 2>&1
CHICORY_V2_EXIT=$?
kill_orphaned_jvms
if [ $CHICORY_V2_EXIT -eq 124 ] || [ $CHICORY_V2_EXIT -eq 137 ]; then
  echo "[$MOD_ID] ERROR: Chicory V2 $(describe_exit $CHICORY_V2_EXIT). See $OUT_DIR/junit_v2.log"
  exit 1
fi

if [ ! -s "$TMP_TRACE_DIR/v2.dtrace.gz" ]; then
  echo "[$MOD_ID] ERROR: Chicory V2 produced no trace file. See $OUT_DIR/junit_v2.log"
  exit 1
fi

mv "$TMP_TRACE_DIR/v1.dtrace.gz" "$OUT_DIR/v1.dtrace.gz"
mv "$TMP_TRACE_DIR/v2.dtrace.gz" "$OUT_DIR/v2.dtrace.gz"

# ---------------------------------------------------------
# 4. Invariant Inference (V1) & Checking (against V2)
# ---------------------------------------------------------
echo "[$MOD_ID] Step 4a/5: Inferring V1 invariants with Daikon..."
rm -f "$OUT_DIR/v1.inv.gz"
timeout --foreground -k 5s "${STEP_TIMEOUT}s" "$JAVA_17/java" -Xmx"$DAIKON_XMX" -cp "$DAIKON_JAR" daikon.Daikon \
  -o "$OUT_DIR/v1.inv.gz" \
  "$OUT_DIR/v1.dtrace.gz" \
  > "$OUT_DIR/daikon_v1.log" 2>&1
DAIKON_EXIT=$?
if [ $DAIKON_EXIT -ne 0 ] || [ ! -s "$OUT_DIR/v1.inv.gz" ]; then
  echo "[$MOD_ID] ERROR: Daikon $(describe_exit $DAIKON_EXIT) without writing v1.inv.gz (heap -Xmx$DAIKON_XMX). See $OUT_DIR/daikon_v1.log"
  exit 1
fi

echo "[$MOD_ID] Step 4b/5: Checking V1 invariants against V2 trace..."
timeout --foreground -k 5s "${STEP_TIMEOUT}s" "$JAVA_17/java" -Xmx"$DAIKON_XMX" -cp "$DAIKON_JAR" daikon.tools.InvariantChecker \
  --conf \
  --verbose \
  "$OUT_DIR/v1.inv.gz" \
  "$OUT_DIR/v2.dtrace.gz" \
  > "$OUT_DIR/inv_check.log" 2>&1
CHECK_EXIT=$?
if [ $CHECK_EXIT -eq 124 ] || [ $CHECK_EXIT -eq 137 ]; then
  echo "[$MOD_ID] ERROR: InvariantChecker $(describe_exit $CHECK_EXIT). See $OUT_DIR/inv_check.log"
  exit 1
fi

# ---------------------------------------------------------
# 5. Verdict & Runtime Logging
# verdict: 0 = Clean, 1 = Flagged (behavioral regression), 2 = Error (compile/pipeline failure, not a behavioral finding)
# ---------------------------------------------------------
# Both JUnit runs happened under Chicory, so compare them with each other: only tests that fail on V2
# and pass on V1 count. Those are split into API-observable failures (count toward the verdict) and
# failures from tests reaching V1 internals a refactoring may change (reported, not counted).
if ! JUNIT_DIFF=$(python3 -I "$ROOT_DIR/scripts/compare_junit.py" \
    "$OUT_DIR/junit_v1.log" "$OUT_DIR/junit_v2.log" "$V1_BIN" "$JAVA_17/javap" "$OUT_DIR/junit_diff.csv"); then
  echo "[$MOD_ID] ERROR: a Chicory JUnit run ended without a JUnit summary (crashed). See $OUT_DIR/junit_v1.log / junit_v2.log"
  exit 1
fi
read -r V2_FAILS V2_INTERNAL <<< "$JUNIT_DIFF"

# Real InvariantChecker output prefixes each violation with a timestamp and "At ppt ...,",
# so "Invariant '" never starts the line -- match it unanchored.
# Excluded from the count (still kept in inv_check.log):
#  - JVM object-identity artifacts: any invariant containing "has only one value", including the
#    array form "... has only one value, of length 1" (hash codes of objects differ between JVMs).
#  - Line-numbered exit points (":::EXIT246"): Daikon names them by source line, and a refactoring
#    moves lines, so V1's EXIT246 and V2's EXIT246 are different return statements. The combined
#    ":::EXIT" point for each method is still checked.
FALSIFIED=$(grep "Invariant '" "$OUT_DIR/inv_check.log" \
  | grep -v "has only one value" \
  | grep -Ev ":::EXIT[0-9]+," \
  | wc -l)

VERDICT=0
if [ "$V2_FAILS" -gt 0 ] || [ "$FALSIFIED" -gt 0 ]; then
  VERDICT=1
fi

END_TIME=$(date +%s)
RUNTIME_SEC=$((END_TIME - START_TIME))

echo "$MOD_ID,$PROJECT,$MODEL,$TARGET_CLASS,$BRANCH_COV,$V2_FAILS,$V2_INTERNAL,$FALSIFIED,$VERDICT,$RUNTIME_SEC" \
  >> "$SUMMARY"

echo "=== [$MOD_ID] Done in ${RUNTIME_SEC}s | Cov: $BRANCH_COV | V2-only Fails: $V2_FAILS (+$V2_INTERNAL internal) | Falsified Inv: $FALSIFIED | Verdict: $VERDICT ==="