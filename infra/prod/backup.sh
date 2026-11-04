#!/usr/bin/env bash
# Encrypted PostgreSQL backup, run on the VPS by cron (README.md). The dump is encrypted with `age` for a key
# kept off the server, so neither the VPS nor the storage provider can read it; then copied off the VPS
# with rclone when BACKUP_REMOTE is set.
#
#   infra/prod/backup.sh            # uses infra/prod/.env
#   ENV_FILE=/etc/taxistes.env infra/prod/backup.sh
set -euo pipefail

HERE="$(cd "$(dirname "$0")" && pwd)"
ENV_FILE="${ENV_FILE:-$HERE/.env}"
set -a; source "$ENV_FILE"; set +a

: "${BACKUP_AGE_RECIPIENT:?set BACKUP_AGE_RECIPIENT (age public key) in $ENV_FILE}"
BACKUP_DIR="${BACKUP_DIR:-/var/backups/taxistes}"
BACKUP_KEEP_DAYS="${BACKUP_KEEP_DAYS:-14}"
command -v age >/dev/null || { echo "age is not installed (apt install age)" >&2; exit 1; }

mkdir -p "$BACKUP_DIR"
chmod 700 "$BACKUP_DIR"
file="$BACKUP_DIR/taxistes-$(date -u +%Y%m%dT%H%M%SZ).dump.age"
tmp="$file.partial"
trap 'rm -f "$tmp"' EXIT

# custom format: compressed, restorable table by table; nothing unencrypted touches the disk
# the local container: when the API runs on it, or when it holds tonight's copy of Supabase (BACKUP_FROM=local-copy,
# README.md "Daily local copy"), which saves downloading the database from Supabase twice a day
if [[ "${DB_HOST:-db}" == db || "${BACKUP_FROM:-}" == local-copy ]]; then
	docker compose -f "$HERE/compose.yml" --env-file "$ENV_FILE" --profile localdb exec -T db \
		pg_dump --format=custom --no-owner --username=taxistes taxistes \
		| age --recipient "$BACKUP_AGE_RECIPIENT" > "$tmp"
else
	# Supabase (the free plan keeps no backup): only our schema and its extensions, not Supabase's own schemas.
	# pg_dump refuses a server newer than itself, hence the image of the server's major version.
	PGPASSWORD="$DB_PASSWORD" docker run --rm -i -e PGPASSWORD "postgres:${SUPABASE_PG_MAJOR:-17}-alpine" \
		pg_dump --format=custom --no-owner --no-privileges --schema=public \
		--extension=postgis --extension=pg_trgm --extension=unaccent \
		"host=$DB_HOST port=${DB_PORT:-5432} dbname=${DB_NAME:-postgres} user=$DB_USERNAME sslmode=${DB_SSLMODE:-require}" \
		| age --recipient "$BACKUP_AGE_RECIPIENT" > "$tmp"
fi
mv "$tmp" "$file"
echo "backup: $file ($(du -h "$file" | cut -f1))"

if [[ -n "${BACKUP_REMOTE:-}" ]]; then
	rclone copy --no-traverse "$file" "$BACKUP_REMOTE"
	echo "backup: copied to $BACKUP_REMOTE"
fi

find "$BACKUP_DIR" -name 'taxistes-*.dump.age' -mtime +"$BACKUP_KEEP_DAYS" -delete
