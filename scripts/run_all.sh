#!/usr/bin/env bash
set -uo pipefail
shopt -s nullglob

# Usage:
#   ./scripts/run_all.sh                     # Regenerate modules.csv & run all models
#   ./scripts/run_all.sh --fresh             # Reset pipeline_summary.csv, regenerate & run all
#   ./scripts/run_all.sh gemini              # Regenerate modules.csv & run 'gemini' only
#   ./scripts/run_all.sh --fresh gemini gpt  # Reset CSV, regenerate & run 'gemini' and 'gpt'

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SINGLE_SCRIPT="$ROOT_DIR/scripts/run_single.sh"
GEN_SCRIPT="$ROOT_DIR/scripts/generate_modules.py"
MODULES_CSV="$ROOT_DIR/modules.csv"
SUMMARY="$ROOT_DIR/results/pipeline_summary.csv"

for required in "$SINGLE_SCRIPT" "$GEN_SCRIPT"; do
  if [ ! -f "$required" ]; then
    echo "ERROR: Required script not found: $required"
    exit 1
  fi
  sed -i 's/\r$//' "$required"
  chmod +x "$required"
done

# ---------------------------------------------------------
# Parse CLI flags (--fresh and optional model names)
# ---------------------------------------------------------
FRESH_RUN=0
REQUESTED_MODELS=()

for arg in "$@"; do
  case "$arg" in
    --fresh)
      FRESH_RUN=1
      ;;
    -h|--help)
      echo "Usage: $0 [--fresh] [model1 model2 ...]"
      exit 0
      ;;
    *)
      REQUESTED_MODELS+=("$arg")
      ;;
  esac
done

model_is_requested() {
  local candidate="$1"
  if [ "${#REQUESTED_MODELS[@]}" -eq 0 ]; then
    return 0
  fi
  for req in "${REQUESTED_MODELS[@]}"; do
    if [ "$req" = "$candidate" ]; then
      return 0
    fi
  done
  return 1
}

# ---------------------------------------------------------
# Always regenerate modules.csv from actual files on disk
# ---------------------------------------------------------
python3 "$GEN_SCRIPT" || exit 1

# ---------------------------------------------------------
# Load tasks from generated root modules.csv
# ---------------------------------------------------------
TASKS=()
while IFS=',' read -r mod_id project row_model target_class _rest || [ -n "${mod_id:-}" ]; do
  mod_id="$(echo "${mod_id:-}" | tr -d '\r' | xargs)"
  project="$(echo "${project:-}" | tr -d '\r' | xargs)"
  row_model="$(echo "${row_model:-}" | tr -d '\r' | xargs)"
  target_class="$(echo "${target_class:-}" | tr -d '\r' | xargs)"

  if [ -z "$mod_id" ] || [[ "$mod_id" == \#* ]] || [ "$mod_id" = "module_id" ]; then
    continue
  fi

  if model_is_requested "$row_model"; then
    TASKS+=("${mod_id}|${project}|${row_model}|${target_class}")
  fi
done < "$MODULES_CSV"

if [ "${#TASKS[@]}" -eq 0 ]; then
  echo "ERROR: No matching tasks found in $MODULES_CSV."
  exit 1
fi

# ---------------------------------------------------------
# Initialize or reset master CSV
# ---------------------------------------------------------
mkdir -p "$ROOT_DIR/results"
if [ "$FRESH_RUN" -eq 1 ]; then
  echo "Resetting $SUMMARY (--fresh)..."
  rm -f "$SUMMARY"
fi

if [ ! -f "$SUMMARY" ]; then
  echo "module_id,project,model,target_class,branch_coverage,junit_v2_failures,junit_v2_internal,falsified_invariants,verdict,runtime_sec" > "$SUMMARY"
fi

ABORTED=0
trap 'echo ""; echo "Batch interrupted by user. Stopping after current step..."; ABORTED=1' INT TERM

BATCH_START=$(date +%s)
TOTAL_RUNS=0
PASSED_RUNS=0
FLAGGED_RUNS=0
ERROR_RUNS=0

echo "============================================================"
echo " Starting Batch Differential Regression Pipeline"
echo " Source CSV : $MODULES_CSV"
echo " Queued Runs: ${#TASKS[@]}"
echo " Summary    : $SUMMARY"
echo "============================================================"

for task in "${TASKS[@]}"; do
  [ "$ABORTED" -eq 1 ] && break

  IFS='|' read -r MOD_ID PROJECT MODEL TARGET_CLASS <<< "$task"

  # Remove any previous row for this (module_id, project, model) to prevent duplicates
  if [ -f "$SUMMARY" ]; then
    awk -F',' -v m="$MOD_ID" -v p="$PROJECT" -v mod="$MODEL" \
      'NR==1 || !($1==m && $2==p && $3==mod)' "$SUMMARY" > "${SUMMARY}.tmp" \
      && mv "${SUMMARY}.tmp" "$SUMMARY"
  fi

  RUN_START=$(date +%s)
  "$SINGLE_SCRIPT" "$MOD_ID" "$PROJECT" "$MODEL" "$TARGET_CLASS"
  EXIT_CODE=$?
  RUN_END=$(date +%s)
  RUN_SEC=$((RUN_END - RUN_START))

  TOTAL_RUNS=$((TOTAL_RUNS + 1))

  if [ $EXIT_CODE -ne 0 ]; then
    echo "[$MOD_ID / $MODEL] WARNING: run_single.sh exited with code $EXIT_CODE. Logging PIPELINE_ERROR and continuing..."
    echo "$MOD_ID,$PROJECT,$MODEL,$TARGET_CLASS,NA,PIPELINE_ERROR,NA,NA,2,$RUN_SEC" >> "$SUMMARY"
    ERROR_RUNS=$((ERROR_RUNS + 1))
  else
    LAST_VERDICT=$(awk -F',' 'END {print $9}' "$SUMMARY")
    if [ "$LAST_VERDICT" = "0" ]; then
      PASSED_RUNS=$((PASSED_RUNS + 1))
    else
      FLAGGED_RUNS=$((FLAGGED_RUNS + 1))
    fi
  fi
done

BATCH_END=$(date +%s)
BATCH_SEC=$((BATCH_END - BATCH_START))

echo "============================================================"
echo " Batch Finished in ${BATCH_SEC}s"
echo " Total Executed : $TOTAL_RUNS"
echo " Verdict 0 (Pass): $PASSED_RUNS"
echo " Verdict 1 (Flag): $FLAGGED_RUNS"
echo " Pipeline Errors : $ERROR_RUNS"
echo " Results saved to: $SUMMARY"
echo "============================================================"