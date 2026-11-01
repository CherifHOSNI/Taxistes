# Points of interest

The places of the map layer (Phase 10): airports, train stations, bus and louage stations, ferry terminals and
taxi ranks. `build.sh` extracts them from OpenStreetMap into `backend/src/main/resources/poi/tunisia-poi.json`,
served as `GET /api/v1/pois` (names in the caller's language, weak ETag, one day of cache).

```sh
infra/poi/build.sh            # reuses the gazetteer's OSM extract (infra/gazetteer/.work/osm), downloads it if missing
REFRESH=1 infra/poi/build.sh  # download a fresh extract first
```

Needs Docker (GDAL runs in a container) and python3. On a Mac with Colima, export
`DOCKER_HOST="unix://$HOME/.colima/default/docker.sock"` first.

## What is kept

| Kind | OSM tags | Rule |
|---|---|---|
| `AIRPORT` | `aeroway=aerodrome` | an `iata` code; not military or private (tags, or "air base" in the name: some bases have an IATA code and no military tag) |
| `TRAIN_STATION` | `railway=station` | not `station=subway\|light_rail\|tram\|monorail\|funicular` |
| `BUS_STATION` | `amenity=bus_station` | gares routières and louage stations |
| `FERRY_TERMINAL` | `amenity=ferry_terminal` | |
| `TAXI_RANK` | `amenity=taxi` | may be unnamed |

Areas become the average of their outline's vertices. A place mapped twice (point and area, or two points) within
300 m with the same kind and name is kept once, the area first. Unnamed places are dropped, except taxi ranks.
Ids follow the gazetteer: `OSM-N…`, `OSM-W…`, `OSM-R…`.

The 2026-10-29 extract gives 461 places: 10 airports, 207 train stations, 150 bus and louage stations, 19 ferry
terminals and 75 taxi ranks.

## Licence

OpenStreetMap data, ODbL 1.0: the file in the repository is the offer of this derived database, and every client
shows "© OpenStreetMap" next to the layer's legend.
