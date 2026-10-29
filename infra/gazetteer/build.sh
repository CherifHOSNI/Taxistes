#!/usr/bin/env bash
# Builds the gazetteer seed (governorates, délégations, municipalités, quartiers) from open data.
# Run offline by a maintainer, never at app start. Needs Docker only (GDAL and PostGIS run in containers).
#
#   infra/gazetteer/build.sh            # download sources if missing, then build
#   REFRESH=1 infra/gazetteer/build.sh  # re-download the sources first
#
# Output: backend/src/main/resources/db/migration/V5_1__gazetteer_data.sql. Never edit an applied
# migration: to publish new data, copy the output to a new version (V5_2, …) that updates the rows.
set -euo pipefail

HERE="$(cd "$(dirname "$0")" && pwd)"
ROOT="$(cd "$HERE/../.." && pwd)"
WORK="$HERE/.work"
OUT="$ROOT/backend/src/main/resources/db/migration/V5_1__gazetteer_data.sql"

GDAL_IMAGE="ghcr.io/osgeo/gdal:ubuntu-small-3.11.4"
# Newer than the app database on purpose: ST_CoverageSimplify needs GEOS ≥ 3.12 (amd64 only, emulated on ARM)
POSTGIS_IMAGE="postgis/postgis:18-3.6"
NET="taxistes-gazetteer"
DB="taxistes-gazetteer-db"

CODAB_URL="https://data.humdata.org/dataset/e47eda48-8f83-4858-b739-dbffb8a50c47/resource/ebe19593-9438-4d14-8291-e65f811e2671/download/tun_admin_boundaries.geojson.zip"
OSM_URL="https://download.geofabrik.de/africa/tunisia-latest.osm.pbf"

mkdir -p "$WORK/codab" "$WORK/osm"

# --- 1. Sources ------------------------------------------------------------------------------
if [[ -n "${REFRESH:-}" || ! -f "$WORK/codab/tun_admin3.geojson" ]]; then
	echo "Downloading OCHA COD-AB Tunisia…"
	curl -fsSL -o "$WORK/codab/codab.zip" "$CODAB_URL"
	unzip -o -q -j "$WORK/codab/codab.zip" tun_admin2.geojson tun_admin3.geojson -d "$WORK/codab"
	rm "$WORK/codab/codab.zip"
fi
if [[ -n "${REFRESH:-}" || ! -f "$WORK/osm/tunisia-latest.osm.pbf" ]]; then
	echo "Downloading Geofabrik Tunisia extract…"
	curl -fsSLR -o "$WORK/osm/tunisia-latest.osm.pbf" "$OSM_URL" # -R: keep the server date
fi
OSM_TIMESTAMP=$(date -r "$WORK/osm/tunisia-latest.osm.pbf" -u +%Y-%m-%d)

# --- 2. Throwaway PostGIS --------------------------------------------------------------------
cleanup() { docker rm -f "$DB" >/dev/null 2>&1 || true; docker network rm "$NET" >/dev/null 2>&1 || true; }
trap cleanup EXIT
cleanup
docker network create "$NET" >/dev/null
docker run -d --platform linux/amd64 --name "$DB" --network "$NET" -e POSTGRES_PASSWORD=gazetteer "$POSTGIS_IMAGE" >/dev/null
# TCP only: during initdb the entrypoint runs a temporary server that listens on the socket alone
until docker exec "$DB" pg_isready -h 127.0.0.1 -U postgres -q 2>/dev/null; do sleep 1; done
docker exec "$DB" psql -U postgres -qc 'CREATE EXTENSION IF NOT EXISTS postgis; CREATE EXTENSION IF NOT EXISTS hstore;'

PG="PG:host=$DB user=postgres password=gazetteer dbname=postgres"
load() { # load <src file> <layer or ""> <table> [ogr2ogr args…]
	local src="$1" layer="$2" table="$3"; shift 3
	docker run --rm --network "$NET" -v "$WORK":/w "$GDAL_IMAGE" \
		ogr2ogr -f PostgreSQL "$PG" "/w/$src" $layer -nln "$table" -lco GEOMETRY_NAME=geom \
		-lco FID=ogc_fid -t_srs EPSG:4326 -nlt PROMOTE_TO_MULTI "$@"
}
echo "Loading sources into PostGIS…"
load codab/tun_admin2.geojson "" src_governorate
load codab/tun_admin3.geojson "" src_delegation
load osm/tunisia-latest.osm.pbf multipolygons src_municipality -where "boundary='municipality'"
load osm/tunisia-latest.osm.pbf multipolygons src_quartier_poly \
	-where "place IN ('suburb','quarter','neighbourhood')"
docker run --rm --network "$NET" -v "$WORK":/w "$GDAL_IMAGE" \
	ogr2ogr -f PostgreSQL "$PG" /w/osm/tunisia-latest.osm.pbf points -nln src_quartier_pt \
	-lco GEOMETRY_NAME=geom -lco FID=ogc_fid -where "place IN ('suburb','quarter','neighbourhood')"

# --- 3. Transform and emit the seed ----------------------------------------------------------
echo "Building the seed…"
docker exec -i "$DB" psql -U postgres -v ON_ERROR_STOP=1 -q \
	-v osm_timestamp="${OSM_TIMESTAMP:-unknown}" -f - < "$HERE/build.sql"
docker exec "$DB" psql -U postgres -qAt -c "SELECT line FROM seed ORDER BY ord" > "$OUT"
docker exec "$DB" psql -U postgres -qAt -c "SELECT level, count(*) FROM area GROUP BY level ORDER BY level"
echo "Wrote $OUT ($(du -h "$OUT" | cut -f1))"
