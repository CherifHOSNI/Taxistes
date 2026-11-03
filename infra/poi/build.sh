#!/usr/bin/env bash
# Builds the points of interest of the map layer (Phase 10): airports, train stations, bus and louage
# stations, ferry terminals and taxi ranks, from the OpenStreetMap extract the gazetteer build downloads.
# Run offline by a maintainer, never at app start. Needs Docker (GDAL runs in a container) and python3.
#
#   infra/poi/build.sh            # reuse infra/gazetteer/.work/osm/tunisia-latest.osm.pbf, download it if missing
#   REFRESH=1 infra/poi/build.sh  # download a fresh extract first
#
# Output: backend/src/main/resources/poi/tunisia-poi.json, served as GET /api/v1/pois.
set -euo pipefail

HERE="$(cd "$(dirname "$0")" && pwd)"
ROOT="$(cd "$HERE/../.." && pwd)"
# shared with the gazetteer build; under $HOME because Colima only mounts the home folder
OSM_DIR="$ROOT/infra/gazetteer/.work/osm"
WORK="$HERE/.work"
OUT="$ROOT/backend/src/main/resources/poi/tunisia-poi.json"
GDAL_IMAGE="ghcr.io/osgeo/gdal:ubuntu-small-3.11.4"
OSM_URL="https://download.geofabrik.de/africa/tunisia-latest.osm.pbf"

mkdir -p "$OSM_DIR" "$WORK" "$(dirname "$OUT")"
if [[ -n "${REFRESH:-}" || ! -f "$OSM_DIR/tunisia-latest.osm.pbf" ]]; then
	echo "Downloading Geofabrik Tunisia extract…"
	curl -fsSLR -o "$OSM_DIR/tunisia-latest.osm.pbf" "$OSM_URL" # -R: keep the server date
fi
OSM_TIMESTAMP=$(date -r "$OSM_DIR/tunisia-latest.osm.pbf" -u +%Y-%m-%d)

extract() { # extract <layer> <where> <output>
	docker run --rm -v "$OSM_DIR":/osm:ro -v "$WORK":/w "$GDAL_IMAGE" \
		ogr2ogr -f GeoJSONSeq "/w/$3" /osm/tunisia-latest.osm.pbf "$1" -where "$2" -t_srs EPSG:4326
}
echo "Extracting candidates…"
rm -f "$WORK"/*.geojsonl
# points keep these tags in other_tags; areas have aeroway and amenity as columns
extract points "other_tags LIKE '%\"aeroway\"=>\"aerodrome\"%' OR other_tags LIKE '%\"railway\"=>\"station\"%'
	OR other_tags LIKE '%\"amenity\"=>\"bus_station\"%' OR other_tags LIKE '%\"amenity\"=>\"ferry_terminal\"%'
	OR other_tags LIKE '%\"amenity\"=>\"taxi\"%'" points.geojsonl
extract multipolygons "aeroway = 'aerodrome' OR amenity IN ('bus_station', 'ferry_terminal', 'taxi')
	OR other_tags LIKE '%\"railway\"=>\"station\"%'" areas.geojsonl

echo "Building the layer…"
python3 -I "$HERE/build.py" "$WORK/points.geojsonl" "$WORK/areas.geojsonl" "$OSM_TIMESTAMP" "$OUT"
