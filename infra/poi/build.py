"""Turns the OSM candidates extracted by build.sh into backend/src/main/resources/poi/tunisia-poi.json.

Kinds: AIRPORT (aeroway=aerodrome with an IATA code: the airports passengers fly from), TRAIN_STATION
(railway=station, not metro or tram), BUS_STATION (amenity=bus_station: gares routières and louage stations),
FERRY_TERMINAL and TAXI_RANK (amenity=taxi). Areas become their centroid; one place mapped both as a point and
as an area, or twice, is kept once.
"""
import json
import math
import re
import sys

HSTORE = re.compile(r'"((?:[^"\\]|\\.)*)"=>"((?:[^"\\]|\\.)*)"')
NOT_TRAINS = {"subway", "light_rail", "monorail", "funicular", "tram"}
DEDUP_METRES = 300


def tags_of(props):
    tags = {k: v.replace('\\"', '"') for k, v in HSTORE.findall(props.get("other_tags") or "")}
    for key in ("name", "aeroway", "amenity"):
        if props.get(key):
            tags[key] = props[key]
    return tags


def kind_of(tags):
    if tags.get("aeroway") == "aerodrome":
        names = " ".join(v for k, v in tags.items() if k.startswith("name")).lower()
        # some air bases carry an IATA code and no military tag: their name gives them away
        military = (tags.get("military") or tags.get("landuse") == "military"
                    or tags.get("aerodrome:type") in ("military", "private")
                    or any(word in names for word in ("air base", "base aérienne", "القاعدة الجوية")))
        return "AIRPORT" if tags.get("iata") and not military and tags.get("access") != "private" else None
    if tags.get("railway") == "station":
        return None if tags.get("station") in NOT_TRAINS else "TRAIN_STATION"
    return {"bus_station": "BUS_STATION", "ferry_terminal": "FERRY_TERMINAL", "taxi": "TAXI_RANK"}.get(tags.get("amenity"))


def centroid(geometry):
    if geometry["type"] == "Point":
        return geometry["coordinates"]
    # average of the outer rings' vertices: enough for stations and airports, which are compact
    rings = [polygon[0] for polygon in geometry["coordinates"]] if geometry["type"] == "MultiPolygon" else [geometry["coordinates"][0]]
    points = [p for ring in rings for p in ring[:-1]]
    return [sum(p[0] for p in points) / len(points), sum(p[1] for p in points) / len(points)]


def clean(value):
    value = re.sub(r"\s+", " ", value or "").strip()
    return value or None


def metres(a, b):
    lat = math.radians((a[1] + b[1]) / 2)
    return math.hypot((a[0] - b[0]) * math.cos(lat), a[1] - b[1]) * 111_320


def main(points_file, areas_file, timestamp, out):
    pois = []
    for path, prefix in ((areas_file, "area"), (points_file, "node")):
        with open(path, encoding="utf-8") as f:
            for line in f:
                feature = json.loads(line)
                props = feature["properties"]
                tags = tags_of(props)
                kind = kind_of(tags)
                if not kind:
                    continue
                name = clean(tags.get("name"))
                names = {
                    "fr": clean(tags.get("name:fr")) or clean(tags.get("name:en")) or name,
                    "en": clean(tags.get("name:en")) or clean(tags.get("name:fr")) or name,
                    "ar": clean(tags.get("name:ar")) or name,
                }
                if kind != "TAXI_RANK" and not any(names.values()):
                    continue  # an unnamed station helps nobody find it
                if prefix == "node":
                    osm_id = "OSM-N" + str(props["osm_id"])
                elif props.get("osm_id"):
                    osm_id = "OSM-R" + str(props["osm_id"])
                else:
                    osm_id = "OSM-W" + str(props["osm_way_id"])
                lon, lat = centroid(feature["geometry"])
                pois.append({"id": osm_id, "kind": kind, "nameFr": names["fr"], "nameEn": names["en"],
                             "nameAr": names["ar"], "lat": round(lat, 5), "lon": round(lon, 5)})

    kept = []
    for poi in pois:  # areas first: the drawn outline wins over a point inside it
        here = (poi["lon"], poi["lat"])
        duplicate = any(k["kind"] == poi["kind"] and metres(here, (k["lon"], k["lat"])) < DEDUP_METRES
                        and (k["nameFr"] == poi["nameFr"] or poi["kind"] == "TAXI_RANK" or not poi["nameFr"])
                        for k in kept)
        if not duplicate:
            kept.append(poi)
    kept.sort(key=lambda p: (p["kind"], p["id"]))

    bundle = {"version": timestamp, "attribution": "© OpenStreetMap contributors (ODbL)", "pois": kept}
    with open(out, "w", encoding="utf-8") as f:
        json.dump(bundle, f, ensure_ascii=False, separators=(",", ":"))
        f.write("\n")
    counts = {}
    for p in kept:
        counts[p["kind"]] = counts.get(p["kind"], 0) + 1
    print(f"Wrote {out}: {len(kept)} points", counts)


if __name__ == "__main__":
    main(*sys.argv[1:5])
