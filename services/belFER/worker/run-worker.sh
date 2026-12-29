#!/usr/bin/env bash
# The laptop as an extra FET worker for belFER on the home lab (ADR 0007).
#
#   services/belFER/worker/run-worker.sh                 help the home lab, 6 searches
#   services/belFER/worker/run-worker.sh --searches=4    fewer, to keep the laptop usable
#   services/belFER/worker/run-worker.sh --server=http://localhost:3001 --name=test
#
# Runs in this terminal until Ctrl-C. Between runs it only asks the server
# every half a minute whether someone has started one; while it helps, it
# keeps the laptop awake (caffeinate) and runs FET in colima.
#
# Before starting it makes sure of three things, and fixes what it can:
#   * colima is running (started if not — it is stopped most of the time);
#   * the belfer-fet:local image is built from services/belFER/fet as it is now;
#   * the token is in ~/.belfer/worker-token (copied from the VM over the
#     `platforma` SSH alias if not — straight into the file, never printed).
set -euo pipefail

cd "$(git -C "$(dirname "$0")" rev-parse --show-toplevel)"

say() { printf '\n== %s\n' "$*"; }

if ! colima status >/dev/null 2>&1; then
  say "Starting colima"
  colima start
fi

# Built every time rather than only when missing: the server turns away a
# worker whose FET differs from its own, so an image left over from before a
# FET bump would sit idle. Docker's cache makes an unchanged Dockerfile cost
# seconds; a changed one compiles FET again, a few minutes, once.
say "Making sure belfer-fet:local is built from the current Dockerfile"
docker build -t belfer-fet:local services/belFER/fet

TOKEN_FILE="$HOME/.belfer/worker-token"
if [ -z "${BELFER_WORKER_TOKEN:-}" ] && [ ! -s "$TOKEN_FILE" ]; then
  say "Fetching the worker token from the home lab"
  mkdir -p "$(dirname "$TOKEN_FILE")"
  (umask 077 && ssh platforma "sed -n 's/^BELFER_WORKER_TOKEN=//p' ~/platforma/.env" > "$TOKEN_FILE")
  if [ ! -s "$TOKEN_FILE" ]; then
    rm -f "$TOKEN_FILE"
    echo "No token on the VM yet — deploy once (infra/deploy-homelab.sh) to create it." >&2
    exit 1
  fi
fi

say "Starting the worker"
exec bazel run //services/belFER/backend:worker -- "$@"
