#!/usr/bin/env bash
# Move the suite's database from Postgres 16 to 18, once.
#
#   upgrade-postgres.sh docker compose -f docker-compose.yml -f docker-compose.homelab.yml
#
# Run from the directory holding the compose files, with the compose command
# that runs the stack as its arguments; infra/deploy-homelab.sh does, on VM 101
# "platforma", before it starts anything. The compose files must already be the
# new ones (postgres:18, volume postgres18_data). The old database must still
# be running, as the old compose files left it.
#
# A major version cannot open another's data directory, and the 18 image keeps
# its data somewhere else anyway (/var/lib/postgresql/18/docker, where 16 used
# /var/lib/postgresql/data). So this is a dump and a restore into a new volume:
#
#   1. stop both backends, so nothing is written after the dump;
#   2. count every table's rows in the old database;
#   3. pg_dump it into backups/, readable only by its owner;
#   4. start 18 on its new, empty volume and restore the dump into it;
#   5. count again, and stop if a single table differs.
#
# The old volume is never written to and is kept. Rolling back is the previous
# docker-compose.yml (postgres:16, postgres_data) and `compose up -d`; once 18
# has run for a while, `docker volume rm <project>_postgres_data` frees it.
#
# It does nothing when 18's volume already exists (moved before) or when 16's
# never did (a new machine: 18 simply starts empty and Flyway fills it).

set -euo pipefail

[[ $# -gt 0 ]] || { echo "usage: $0 <compose command…>" >&2; exit 2; }
COMPOSE=("$@")
PROJECT="${PROJECT:-$(basename "$PWD")}"
OLD_VOLUME="${PROJECT}_postgres_data"
NEW_VOLUME="${PROJECT}_postgres18_data"

say() { printf '  %s\n' "$*"; }
volume_exists() { docker volume inspect "$1" >/dev/null 2>&1; }

if volume_exists "$NEW_VOLUME"; then say "already on Postgres 18"; exit 0; fi
if ! volume_exists "$OLD_VOLUME"; then say "no Postgres 16 data here; 18 starts empty"; exit 0; fi

old="$(docker ps -q --filter "label=com.docker.compose.project=$PROJECT" \
                    --filter "label=com.docker.compose.service=postgres")"
[[ -n "$old" ]] || { echo "the Postgres 16 container is not running; start it with the old compose files first" >&2; exit 1; }
docker exec "$old" postgres --version | grep ' 16\.' >/dev/null \
  || { echo "the running database is not Postgres 16: $(docker exec "$old" postgres --version)" >&2; exit 1; }

# Exact counts, table by table, in both schemas. query_to_xml runs a count per
# table inside one statement, so no function has to be created to do it.
COUNTS="SELECT table_schema || '.' || table_name || ' ' ||
               (xpath('/row/c/text()', query_to_xml(
                  format('SELECT count(*) AS c FROM %I.%I', table_schema, table_name),
                  false, true, '')))[1]::text
        FROM information_schema.tables
        WHERE table_schema IN ('delfin', 'belfer') AND table_type = 'BASE TABLE'
        ORDER BY 1"
counts() { docker exec "$1" psql -U delfin -d delfin -XAtc "$COUNTS"; }

say "stopping the backends"
"${COMPOSE[@]}" stop delfin-backend belfer-backend >/dev/null

before="$(counts "$old")"
say "$(wc -l <<<"$before" | tr -d ' ') tables, $(awk '{ n += $2 } END { print n }' <<<"$before") rows in Postgres 16"

umask 077
mkdir -p backups
dump="backups/postgres16-$(date +%F-%H%M%S).dump"
docker exec "$old" pg_dump -U delfin -Fc delfin > "$dump"
[[ "$(head -c 5 "$dump")" == "PGDMP" ]] || { echo "$dump is not a pg_dump archive" >&2; exit 1; }
say "dumped to $dump ($(du -h "$dump" | cut -f1))"

# From here a failure leaves the backends stopped. Removing 18's half-made
# volume on the way out means the next attempt starts again from 16's, which
# nothing here touches.
cleanup() {
  echo "the move did not finish; removing Postgres 18's volume so it can be retried" >&2
  "${COMPOSE[@]}" rm -sf postgres >/dev/null 2>&1 || true
  docker volume rm "$NEW_VOLUME" >/dev/null 2>&1 || true
  echo "Postgres 16's data is untouched in $OLD_VOLUME, and the dump is $dump." >&2
  echo "To go back: the previous compose files, then compose up -d." >&2
}
trap cleanup ERR

say "starting Postgres 18 on $NEW_VOLUME"
"${COMPOSE[@]}" up -d postgres >/dev/null
new="$("${COMPOSE[@]}" ps -q postgres)"

# The entrypoint runs a temporary server while it creates the database, and
# pg_isready answers yes to that one too. Restoring into it would be cut off
# when it restarts, so wait for the line that says initialisation is over.
# (grep without -q throughout: -q quits early, and under pipefail the writer's
# SIGPIPE would fail a pipeline that found what it looked for.)
for _ in $(seq 1 60); do
  docker logs "$new" 2>&1 | grep 'PostgreSQL init process complete' >/dev/null && break
  sleep 2
done
docker logs "$new" 2>&1 | grep 'PostgreSQL init process complete' >/dev/null \
  || { echo "Postgres 18 did not finish initialising" >&2; false; }
until docker exec "$new" pg_isready -U delfin -d delfin -q; do sleep 1; done
docker exec "$new" postgres --version | grep ' 18\.' >/dev/null \
  || { echo "the new database is not Postgres 18" >&2; false; }

say "restoring"
docker exec -i "$new" pg_restore -U delfin -d delfin --exit-on-error < "$dump"
docker exec "$new" psql -U delfin -d delfin -XqAtc 'ANALYZE'

after="$(counts "$new")"
if [[ "$before" != "$after" ]]; then
  echo "the row counts differ:" >&2
  diff <(echo "$before") <(echo "$after") >&2 || true
  false
fi
trap - ERR
say "Postgres 18 holds the same $(wc -l <<<"$after" | tr -d ' ') tables and row counts"
say "Postgres 16's data stays in $OLD_VOLUME until removed by hand"
