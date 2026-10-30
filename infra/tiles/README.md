# Base map (self-hosted tiles)

Plan §4: the map must not send visitors' addresses to a third party, so the base map is served from our own
host. `build.sh` produces everything in `dist/` (gitignored):

| File | What |
|---|---|
| `tunisia.pmtiles` (~170 MB) | Protomaps vector tiles of Tunisia, zoom 0–15, extracted from the daily planet build |
| `styles/{fr,ar,en}.json` | MapLibre styles (Protomaps "light"), labels in the app language |
| `fonts/`, `sprites/` | glyphs (with Arabic) and icons used by the styles |

```sh
TILES_URL=https://taxistes.tn/tiles infra/tiles/build.sh   # needs Docker and Node; ~20 s
```

Serve `dist/` at `TILES_URL` with HTTP range requests (any static server or nginx), then set the web app's
`MAP_STYLE_URL=$TILES_URL/styles/{lang}.json`: the app replaces `{lang}` with `fr`, `ar` or `en`. The styles
read the archive through `pmtiles://` URLs: the web registers the protocol, MapLibre Native reads it as is.

For local development, `ng serve` can proxy `/tiles` to a static server:

```sh
TILES_URL=http://localhost:4200/tiles infra/tiles/build.sh
npx http-server infra/tiles/dist -p 8099 &
TILES_TARGET=http://localhost:8099 npm start   # in web/, then set mapStyleUrl in public/config.json
```

Licences: map data © OpenStreetMap contributors (ODbL), tiles by Protomaps, fonts Noto (OFL, `fonts/OFL.txt`).
The styles carry the attribution.
