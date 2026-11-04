#!/usr/bin/env bash
# One-off copy of the local PostGIS container's database into an EMPTY Supabase project (README.md "Database on
# Supabase"). Run on the VPS once .env holds the Supabase DB_* settings. The API is stopped during the copy (no
# write is lost) and started again by you afterwards, on Supabase. The local volume is left untouched, so going
# back is only a matter of the DB_* settings.
#
#   infra/prod/migrate-to-supabase.sh            # uses infra/prod/.env
set -euo pipefail

HERE="$(cd "$(dirname "$0")" && pwd)"
ENV_FILE="${ENV_FILE:-$HERE/.env}"
set -a; source "$ENV_FILE"; set +a

[[ "${DB_HOST:-db}" != db ]] || { echo "DB_HOST in $ENV_FILE is still the local container: set the Supabase pooler" >&2; exit 1; }
: "${DB_USERNAME:?set DB_USERNAME (postgres.<project ref>) in $ENV_FILE}"
: "${DB_PASSWORD:?set DB_PASSWORD (the Supabase one) in $ENV_FILE}"
PG_IMAGE="postgres:${SUPABASE_PG_MAJOR:-17}-alpine"

compose() { docker compose -f "$HERE/compose.yml" --env-file "$ENV_FILE" --profile localdb "$@"; }
# psql/pg_restore of the server's major version, against Supabase; the password stays out of the command line
supabase() {
	PGPASSWORD="$DB_PASSWORD" docker run --rm -i -e PGPASSWORD -e PGHOST="$DB_HOST" -e PGPORT="${DB_PORT:-5432}" \
		-e PGDATABASE="${DB_NAME:-postgres}" -e PGUSER="$DB_USERNAME" -e PGSSLMODE="${DB_SSLMODE:-require}" \
		-v "$work:/work:ro" "$PG_IMAGE" "$@"
}
# exact row count of every table of ours (spatial_ref_sys belongs to PostGIS and differs between versions)
COUNTS="SELECT table_name || ' ' || (xpath('/row/c/text()', query_to_xml(format('SELECT count(*) AS c FROM public.%I', table_name), false, true, '')))[1]::text
FROM information_schema.tables WHERE table_schema = 'public' AND table_type = 'BASE TABLE' AND table_name <> 'spatial_ref_sys'
ORDER BY 1"

# under TMPDIR when set (the dump is mounted into the client container: the directory must be visible to Docker)
work="$(mktemp -d "${TMPDIR:-/tmp}/taxistes-migrate.XXXXXX")"
chmod 700 "$work"
trap 'rm -rf "$work"' EXIT

echo "1/5 checking that the Supabase database is empty"
existing="$(supabase psql -XAtq -c "SELECT count(*) FROM information_schema.tables WHERE table_schema = 'public' AND table_name <> 'spatial_ref_sys'")"
if [[ "$existing" != 0 ]]; then
	echo "Supabase already has $existing table(s) in public (did the API start on it?)." >&2
	echo "Reset it first (Dashboard > Settings > General > Reset, or a new project), then run this again." >&2
	exit 1
fi

echo "2/5 stopping the API (the site answers 502 until step 5)"
compose up -d --wait db
compose stop backend

echo "3/5 dumping the local database"
# our schema and the extensions the migrations create; not the topology/tiger ones the postgis image adds
compose exec -T db pg_dump --format=custom --no-owner --no-privileges --schema=public \
	--extension=postgis --extension=pg_trgm --extension=unaccent --username=taxistes taxistes > "$work/taxistes.dump"
compose exec -T db psql -XAtq --username=taxistes taxistes -c "$COUNTS" > "$work/local.counts"
echo "    $(du -h "$work/taxistes.dump" | cut -f1), $(wc -l < "$work/local.counts") tables"

echo "4/5 restoring into Supabase (one transaction: all or nothing)"
# comments on extensions and on the public schema belong to Supabase's admin role: skip them
supabase pg_restore --list /work/taxistes.dump \
	| grep -Ev 'COMMENT - (EXTENSION|SCHEMA public)|SCHEMA - public ' > "$work/restore.list"
supabase pg_restore --no-owner --no-privileges --single-transaction --exit-on-error \
	--use-list=/work/restore.list --dbname="${DB_NAME:-postgres}" /work/taxistes.dump

echo "5/5 comparing row counts"
supabase psql -XAtq -c "$COUNTS" > "$work/supabase.counts"
if ! diff "$work/local.counts" "$work/supabase.counts"; then
	echo "Row counts differ (above: < local, > Supabase). The API stays stopped; nothing was changed locally." >&2
	exit 1
fi
echo "    identical row counts in $(wc -l < "$work/local.counts") tables"

cat <<EOF

Done. Now:
  1. Supabase dashboard: switch the Data API off (README.md), if not done yet.
  2. Start the API on Supabase (Flyway applies V14, which takes the Data API roles' rights away):
       docker compose -f infra/prod/compose.yml --env-file infra/prod/.env up -d --wait backend
  3. Once the site works, stop the local database (its volume stays, as a fallback):
       docker compose -f infra/prod/compose.yml --env-file infra/prod/.env --profile localdb stop db
EOF
