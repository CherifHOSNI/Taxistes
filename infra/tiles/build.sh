#!/usr/bin/env bash
# Builds the self-hosted base map (plan §4): a Protomaps PMTiles extract of Tunisia, its fonts and
# sprites, and one MapLibre style per language. Run offline by a maintainer; needs Docker and Node.
#
#   TILES_URL=https://taxistes.tn/tiles infra/tiles/build.sh   # public URL the files will be served from
#   BUILD=20261029 infra/tiles/build.sh                        # a given daily build instead of the latest
#
# Output in infra/tiles/dist/ (gitignored), served as-is under TILES_URL with HTTP range requests:
#   tunisia.pmtiles  styles/{fr,ar,en}.json  fonts/<fontstack>/<range>.pbf  sprites/light[@2x].{json,png}
set -euo pipefail

HERE="$(cd "$(dirname "$0")" && pwd)"
WORK="$HERE/.work"
OUT="$HERE/dist"
TILES_URL="${TILES_URL:-http://localhost:8088/tiles}"
TILES_URL="${TILES_URL%/}"

PMTILES_IMAGE="protomaps/go-pmtiles:v1.31.2"
BASEMAPS_VERSION="5.7.2"                                        # npm @protomaps/basemaps (style layers)
ASSETS_COMMIT="028c18f713baecad011301ff7a69acc39bcc2ae7"        # github.com/protomaps/basemaps-assets
# Tunisia with its islands (La Galite, Kerkennah, Djerba) and a margin of sea
BBOX="7.0,30.0,11.9,37.7"
MAX_ZOOM=15

mkdir -p "$WORK" "$OUT/styles"

# --- 1. Tiles -----------------------------------------------------------------------------------
if [[ -z "${BUILD:-}" ]]; then
	BUILD=$(curl -fsSL https://build-metadata.protomaps.dev/builds.json \
		| node -e 'const b=JSON.parse(require("fs").readFileSync(0));process.stdout.write(b.at(-1).key.replace(".pmtiles",""))')
fi
echo "Extracting Tunisia from Protomaps build $BUILD (only the needed byte ranges are downloaded)…"
docker run --rm -v "$OUT":/out "$PMTILES_IMAGE" extract "https://build.protomaps.com/$BUILD.pmtiles" \
	/out/tunisia.pmtiles --bbox="$BBOX" --maxzoom="$MAX_ZOOM"
echo "$BUILD" > "$OUT/BUILD"

# --- 2. Fonts and sprites -----------------------------------------------------------------------
if [[ ! -d "$WORK/basemaps-assets-$ASSETS_COMMIT" ]]; then
	echo "Downloading fonts and sprites…"
	curl -fsSL "https://codeload.github.com/protomaps/basemaps-assets/tar.gz/$ASSETS_COMMIT" | tar -xz -C "$WORK"
fi
ASSETS="$WORK/basemaps-assets-$ASSETS_COMMIT"
rm -rf "$OUT/fonts" "$OUT/sprites"
mkdir -p "$OUT/fonts" "$OUT/sprites"
for font in "Noto Sans Regular" "Noto Sans Medium" "Noto Sans Italic"; do
	cp -R "$ASSETS/fonts/$font" "$OUT/fonts/"
done
# the app's own layers ask for "Noto Sans Bold", the name OpenFreeMap uses: alias the medium weight
cp -R "$ASSETS/fonts/Noto Sans Medium" "$OUT/fonts/Noto Sans Bold"
cp "$ASSETS/fonts/OFL.txt" "$OUT/fonts/"
cp "$ASSETS"/sprites/v4/light{.json,.png,@2x.json,@2x.png} "$OUT/sprites/"

# --- 3. Styles ----------------------------------------------------------------------------------
if [[ ! -d "$WORK/node/node_modules/@protomaps/basemaps" ]] \
	|| ! grep -q "\"version\": \"$BASEMAPS_VERSION\"" "$WORK/node/node_modules/@protomaps/basemaps/package.json"; then
	npm install --silent --no-audit --no-fund --prefix "$WORK/node" "@protomaps/basemaps@$BASEMAPS_VERSION"
fi
NODE_PATH="$WORK/node/node_modules" node "$HERE/styles.mjs" "$TILES_URL" "$OUT/styles"

du -sh "$OUT"/tunisia.pmtiles "$OUT"/fonts "$OUT"/sprites
echo "Done. Serve $OUT at $TILES_URL, then set MAP_STYLE_URL=$TILES_URL/styles/{lang}.json"
