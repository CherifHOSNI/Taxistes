#!/usr/bin/env bash
# Daily copy of the Supabase database into the local PostGIS container (compose profile `localdb`), run by cron
# (README.md "Daily local copy"). The local copy is a warm fallback: switching DB_HOST back to `db` runs the API
# on it, at most a day old. The previous copy is kept as database `taxistes_prev`.
#
#   infra/prod/sync-from-supabase.sh            # uses infra/prod/.env
set -euo pipefail

HERE="$(cd "$(dirname "$0")" && pwd)"
ENV_FILE="${ENV_FILE:-$HERE/.env}"
set -a; source "$ENV_FILE"; set +a

[[ "${DB_HOST:-db}" != db ]] || { echo "DB_HOST is the local container: the API runs on it, nothing to copy" >&2; exit 1; }
: "${DB_USERNAME:?set DB_USERNAME in $ENV_FILE}"
: "${DB_PASSWORD:?set DB_PASSWORD in $ENV_FILE}"
PG_IMAGE="postgres:${SUPABASE_PG_MAJOR:-17}-alpine"

compose() { docker compose -f "$HERE/compose.yml" --env-file "$ENV_FILE" --profile localdb "$@"; }
# the same client, inside the local container's network: localhost is trusted there, and an older psql would
# not understand the \restrict lines that recent pg_dump versions write
local_pg() {
	docker run --rm -i --network "container:$db_id" -e PGHOST=127.0.0.1 -e PGUSER=taxistes \
		-e PGOPTIONS='-c client_min_messages=warning' "$PG_IMAGE" "$@"
}
local_psql() { local_pg psql -X -v ON_ERROR_STOP=1 "$@"; }
# client of the Supabase server's version (pg_dump refuses a newer server); password kept off the command line
supabase() {
	PGPASSWORD="$DB_PASSWORD" docker run --rm -i -e PGPASSWORD -e PGHOST="$DB_HOST" -e PGPORT="${DB_PORT:-5432}" \
		-e PGDATABASE="${DB_NAME:-postgres}" -e PGUSER="$DB_USERNAME" -e PGSSLMODE="${DB_SSLMODE:-require}" \
		"$PG_IMAGE" "$@"
}
COUNTS="SELECT table_name || ' ' || (xpath('/row/c/text()', query_to_xml(format('SELECT count(*) AS c FROM public.%I', table_name), false, true, '')))[1]::text
FROM information_schema.tables WHERE table_schema = 'public' AND table_type = 'BASE TABLE' AND table_name <> 'spatial_ref_sys'
ORDER BY 1"

work="$(mktemp -d "${TMPDIR:-/tmp}/taxistes-sync.XXXXXX")"
chmod 700 "$work"
trap 'rm -rf "$work"' EXIT

started=$(date +%s)
compose up -d --wait db >/dev/null 2>&1
db_id="$(compose ps -q db)"
local_major="$(local_psql -d postgres -Atq -c "SHOW server_version_num" | cut -c1-2)"
if [[ "$local_major" != "${SUPABASE_PG_MAJOR:-17}" ]]; then
	echo "sync: the local container runs PostgreSQL $local_major, Supabase ${SUPABASE_PG_MAJOR:-17}: a dump only restores into" \
		"the same major version. Set LOCAL_PG_MAJOR=${SUPABASE_PG_MAJOR:-17} and LOCAL_DB_VOLUME=dbdata17 in .env" \
		"(the old volume is kept) and run this again." >&2
	exit 1
fi

supabase psql -XAtq -c "$COUNTS" > "$work/supabase.counts"
# an empty or half-created Supabase database (before migrate-to-supabase.sh) must not replace the local data
if ! grep -q '^flyway_schema_history ' "$work/supabase.counts"; then
	echo "sync: Supabase has no Taxistes schema yet (run migrate-to-supabase.sh first); local data left as is" >&2
	exit 1
fi
# our schema and its extensions only (not Supabase's own schemas)
supabase pg_dump --format=custom --no-owner --no-privileges --schema=public \
	--extension=postgis --extension=pg_trgm --extension=unaccent > "$work/supabase.dump"

# into a new database, in one transaction (a failure leaves the current copy alone)
local_psql -d postgres -q -c "DROP DATABASE IF EXISTS taxistes_new" -c "CREATE DATABASE taxistes_new"
# the dump creates the public schema itself (Supabase gives it an owner of its own)
local_psql -d taxistes_new -q -c "DROP SCHEMA public"
local_pg pg_restore --no-owner --no-privileges --single-transaction --exit-on-error -d taxistes_new \
	< "$work/supabase.dump"
# pg_dump reads one snapshot and the restore is all or nothing, so the copy is consistent; row counts may differ
# from the ones read before the dump (the API keeps writing), the list of tables may not
local_psql -d taxistes_new -Atq -c "$COUNTS" > "$work/local.counts"
if ! diff <(cut -d' ' -f1 "$work/supabase.counts") <(cut -d' ' -f1 "$work/local.counts") >&2; then
	echo "sync: tables differ (< Supabase, > copy); the previous local copy is left in place" >&2
	exit 1
fi
rows="$(awk '{ n += $2 } END { print n }' "$work/local.counts")"

# swap: new → taxistes, old → taxistes_prev (nothing is connected to them: the API runs on Supabase)
had_copy="$(local_psql -d postgres -Atq -c "SELECT count(*) FROM pg_database WHERE datname = 'taxistes'")"
local_psql -d postgres -q -c "DROP DATABASE IF EXISTS taxistes_prev"
if [[ "$had_copy" == 1 ]]; then
	local_psql -d postgres -q -c "ALTER DATABASE taxistes RENAME TO taxistes_prev"
fi
local_psql -d postgres -q -c "ALTER DATABASE taxistes_new RENAME TO taxistes"

echo "sync: $(date -u +%FT%TZ) $(wc -l < "$work/local.counts" | tr -d ' ') tables," \
	"$rows rows, $(du -h "$work/supabase.dump" | cut -f1) dump, $(( $(date +%s) - started )) s"
