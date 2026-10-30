#!/usr/bin/env bash
# Fills the LOCAL development database (the `db` service of infra/docker-compose.yml) with demo reports.
#
#   infra/dev-seed/seed.sh            # 100 000 reports around the main Tunisian cities
#   N=20000 infra/dev-seed/seed.sh    # another volume
#   infra/dev-seed/seed.sh --clean    # remove the demo data
#
# Start the backend once before, so that Flyway has applied every migration. Never run against production:
# the script only talks to the local compose container.
set -euo pipefail

HERE="$(cd "$(dirname "$0")" && pwd)"
COMPOSE=(docker compose -f "$HERE/../docker-compose.yml")
PSQL=("${COMPOSE[@]}" exec -T db psql -U taxistes -d taxistes -v ON_ERROR_STOP=1 -q)

if [[ "${1:-}" == "--clean" ]]; then
	"${PSQL[@]}" < "$HERE/clean.sql"
	echo "Demo data removed."
	exit 0
fi

# a second run adds a second batch: clean first so the volume stays what was asked for
"${PSQL[@]}" < "$HERE/clean.sql"
time "${PSQL[@]}" -v n="${N:-100000}" < "$HERE/seed.sql"
