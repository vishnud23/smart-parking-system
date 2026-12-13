#!/usr/bin/env bash
# ---------------------------------------------------------------------------
#  Smart Parking - iFogSim : build and run all three placement strategies
#
#  Usage:   IFOGSIM_HOME=/path/to/iFogSim ./scripts/run_all.sh [extra options]
#  Example: IFOGSIM_HOME=~/iFogSim ./scripts/run_all.sh --zones 6 --slots 8
#
#  IFOGSIM_HOME must be a checkout of https://github.com/Cloudslab/iFogSim
#  (the folder that contains src/ and jars/).
# ---------------------------------------------------------------------------
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
IFOGSIM_HOME="${IFOGSIM_HOME:-$ROOT/../iFogSim}"

if [ ! -d "$IFOGSIM_HOME/src" ] || [ ! -d "$IFOGSIM_HOME/jars" ]; then
  echo "iFogSim not found at: $IFOGSIM_HOME"
  echo "Set IFOGSIM_HOME to your iFogSim checkout (folder containing src/ and jars/)."
  exit 1
fi

BUILD="$ROOT/build"
CP="$IFOGSIM_HOME/jars/*"
mkdir -p "$BUILD/classes"

echo "==> Compiling iFogSim + Smart Parking sources"
find "$IFOGSIM_HOME/src" "$ROOT/src" -name '*.java' > "$BUILD/sources.txt"
javac -nowarn -encoding UTF-8 -cp "$CP" -d "$BUILD/classes" @"$BUILD/sources.txt"

cd "$ROOT"
for MODE in CLOUD FOG EDGEWARDS; do
  echo
  echo "==> Running strategy: $MODE"
  java -cp "$BUILD/classes:$CP" org.fog.smartparking.SmartParkingSimulation --mode "$MODE" "$@"
done

echo
echo "All strategies complete. Open results/dashboard.html in a browser."
