#!/usr/bin/env bash
# The anonymised sample sheet through the real FET engine, on demand.
#
#   services/belFER/fet/check-sample.sh                60 seconds of search
#   services/belFER/fet/check-sample.sh --limit=15     a quicker look
#   services/belFER/fet/check-sample.sh --keep         keep the .fet file and FET's output
#
# Says whether FET loads the file the app would export, how many activities it
# placed, and what it said if it gave up. Fails if the file does not load or
# FET calls the timetable impossible; running out of time while still placing
# is not a failure. Needs docker, but no database and no real data.
# See services/belFER/docs/RUNLOG.md, "Checking the export against FET".
set -euo pipefail

cd "$(git -C "$(dirname "$0")" rev-parse --show-toplevel)"

say() { printf '\n== %s\n' "$*"; }

if ! docker info >/dev/null 2>&1 && command -v colima >/dev/null; then
  say "Starting colima"
  colima start
fi

# Every time rather than only when missing, as run-worker.sh does: an image
# from before a FET bump would check the wrong engine. Unchanged, it costs
# seconds; the first build compiles FET, a few minutes.
say "Making sure belfer-fet:local is built from the current Dockerfile"
docker build -t belfer-fet:local services/belFER/fet

say "Checking the sample sheet"
exec bazel run //services/belFER/backend:check_sample -- "$@"
