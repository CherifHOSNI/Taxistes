# Gazetteer

The administrative areas a reporter can pick (plan §9): 24 governorates, 264 délégations, 338
municipalités and ~310 quartiers, in English, French and Arabic. `build.sh` turns open data into
`backend/src/main/resources/db/migration/V5_1__gazetteer_data.sql`; the app serves it from PostGIS and as
`GET /api/v1/areas/bundle` for the on-device lookups of the native apps.

```sh
infra/gazetteer/build.sh            # needs Docker only; sources are cached in .work/ (gitignored)
REFRESH=1 infra/gazetteer/build.sh  # download fresh sources first
```

On a Mac with Colima, export `DOCKER_HOST="unix://$HOME/.colima/default/docker.sock"` first. The work
directory must sit under `$HOME`, because Colima only mounts the home folder.

## Sources and licences

| Level | Source | Licence | Notes |
|---|---|---|---|
| Governorate, délégation | [OCHA COD-AB Tunisia](https://data.humdata.org/dataset/cod-ab-tun) (HDX), valid 2022-11-15 | CC BY-IGO 3.0 | French + Arabic names; INS pcodes |
| Municipalité | OpenStreetMap `boundary=municipality` ([Geofabrik extract](https://download.geofabrik.de/africa/tunisia.html)) | ODbL 1.0 | 338 of ~350; OSM has no municipalities at any `admin_level` |
| Quartier | OpenStreetMap `place=suburb\|quarter\|neighbourhood` | ODbL 1.0 | mostly points, sparse outside big cities |

Imadas (COD-AB adm4, OSM `admin_level=6`) are deliberately not imported (plan §9.6).

**Attribution required** in every client's About screen: "Administrative boundaries: OCHA / HDX (CC BY-IGO)
and © OpenStreetMap contributors (ODbL)". The OSM-derived rows are a derivative database under ODbL: the
seed in this repository is the offer of that database.

## Codes

- Governorates keep ISO 3166-2 (`TN-11`). COD-AB uses INS codes, which differ (INS `TN15` is Nabeul,
  ISO `TN-21`): `build.sql` maps them explicitly and fails on an unknown one.
- Délégation = ISO governorate + 2-digit INS suffix: INS `TN1251` → `TN-12-51`.
- OSM areas = `OSM-` + element type + id: `OSM-R7209680` (relation), `OSM-N1164941677` (node), `OSM-W…`.
  A deleted and re-created OSM element gets a new code; old reports keep pointing at the old row.

## Geometry rules (shared by the server and the apps)

- Délégations are simplified together as one coverage (~50 m, `ST_CoverageSimplify`), so neighbours share
  their borders exactly. A governorate is the union of its délégations. Municipalities and quartier polygons
  are simplified one by one. Every coordinate is rounded to 4 decimals (~11 m).
- Cross-links are spatial: a municipality belongs to a délégation (and the other way round) only when ≥ 90 %
  of its surface lies inside it; otherwise the link is NULL.
- Point lookup is documented on `GET /api/v1/areas/bundle` and implemented in `AreaLocator`. The apps must
  follow it exactly, so that a GPS fix gives the same area on the device and on the server.

## Publishing new data

Never edit an applied migration. Run the build, then turn its output into a new migration (`V5_x__…`)
that updates rows by `code` and sets `valid_to` on areas that disappeared, instead of deleting them, because
reports reference them. Bump `gazetteer_meta.version` so that the apps re-download the bundle.
