-- Turns the raw COD-AB and OSM tables loaded by build.sh into the rows of `admin_area`, then writes
-- them as SQL statements into the `seed` table (one statement per line, read back by build.sh).
--
-- Geometry rules:
--   * Polygons are simplified to ~50 m and rounded to 4 decimals (~11 m). The server and the apps both
--     use exactly these shapes, so a GPS fix resolves to the same area on the device and on the server.
--   * Délégations are one coverage (COD-AB) and are simplified together, so neighbours keep a shared
--     border with no gaps or overlaps. Each governorate is the union of its délégations.
--   * Cross-hierarchy links (a délégation's municipality, a municipality's délégation) are derived
--     spatially: one unit "belongs" to another only when ≥ 90 % of its surface lies inside it.

\set tol 0.0005
\set grid 0.0001

CREATE OR REPLACE FUNCTION clean(t text) RETURNS text LANGUAGE sql IMMUTABLE AS $$
	-- OSM names often carry bidi control characters pasted from word processors
	SELECT nullif(btrim(regexp_replace(t, E'[‎‏‪-‮⁦-⁩]', '', 'g')), '')
$$;

CREATE OR REPLACE FUNCTION tidy(g geometry) RETURNS geometry LANGUAGE sql IMMUTABLE AS $$
	SELECT ST_Multi(ST_CollectionExtract(ST_MakeValid(ST_ReducePrecision(ST_MakeValid(g), 0.0001)), 3))
$$;

CREATE TABLE area (
	code        varchar(16) PRIMARY KEY,
	level       varchar(16) NOT NULL,
	parent_code varchar(16),
	gov_code    varchar(16),
	del_code    varchar(16),
	muni_code   varchar(16),
	name_en     text NOT NULL,
	name_fr     text NOT NULL,
	name_ar     text NOT NULL,
	geom        geometry(MultiPolygon, 4326),
	centroid    geometry(Point, 4326) NOT NULL,
	source      varchar(16) NOT NULL,
	source_ref  varchar(32) NOT NULL,
	valid_from  date
);

-- --- Governorates + délégations (OCHA COD-AB, one coverage) -----------------------------------
-- COD-AB pcodes are INS codes, which differ from ISO 3166-2 (INS TN15 Nabeul = ISO TN-21). Public
-- codes stay ISO for governorates; a délégation is the ISO governorate + its 2-digit INS suffix.
CREATE TABLE ins_iso (ins text PRIMARY KEY, iso text NOT NULL UNIQUE);
INSERT INTO ins_iso VALUES
	('TN11', 'TN-11'), ('TN12', 'TN-12'), ('TN13', 'TN-13'), ('TN14', 'TN-14'),
	('TN15', 'TN-21'), ('TN16', 'TN-22'), ('TN17', 'TN-23'),
	('TN21', 'TN-31'), ('TN22', 'TN-32'), ('TN23', 'TN-33'), ('TN24', 'TN-34'),
	('TN31', 'TN-51'), ('TN32', 'TN-52'), ('TN33', 'TN-53'), ('TN34', 'TN-61'),
	('TN41', 'TN-41'), ('TN42', 'TN-42'), ('TN43', 'TN-43'),
	('TN51', 'TN-81'), ('TN52', 'TN-82'), ('TN53', 'TN-83'),
	('TN61', 'TN-71'), ('TN62', 'TN-72'), ('TN63', 'TN-73');

CREATE TABLE coverage AS
SELECT 'GOVERNORATE' AS level, i.iso AS code, NULL::text AS parent_code,
       g.adm2_name AS name_fr, g.adm2_name1 AS name_ar, g.adm2_pcode AS ref, g.valid_on, g.geom
FROM src_governorate g JOIN ins_iso i ON i.ins = g.adm2_pcode
UNION ALL
SELECT 'DELEGATION', i.iso || '-' || substr(d.adm3_pcode, 5), i.iso,
       d.adm3_name, d.adm3_name1, d.adm3_pcode, d.valid_on, d.geom
FROM src_delegation d JOIN ins_iso i ON i.ins = left(d.adm3_pcode, 4);

DO $$ BEGIN
	IF (SELECT count(*) FROM coverage) <> (SELECT count(*) FROM src_governorate) + (SELECT count(*) FROM src_delegation) THEN
		RAISE EXCEPTION 'COD-AB pcode without an ISO mapping';
	END IF;
END $$;

-- délégations are simplified as one coverage; a governorate is exactly the union of its délégations,
-- so "the governorate of a point" is the same whichever level is asked first
CREATE TABLE coverage_simple AS
SELECT code, tidy(ST_CoverageSimplify(geom, :tol) OVER ()) AS geom
FROM (SELECT code, (ST_Dump(ST_MakeValid(geom))).geom AS geom FROM coverage WHERE level = 'DELEGATION') parts;

CREATE TABLE coverage_geom AS
SELECT code, tidy(ST_Union(geom)) AS geom FROM coverage_simple GROUP BY code;
INSERT INTO coverage_geom
SELECT c.parent_code, tidy(ST_Union(g.geom))
FROM coverage_geom g JOIN coverage c ON c.code = g.code
GROUP BY c.parent_code;

INSERT INTO area (code, level, parent_code, name_en, name_fr, name_ar, geom, centroid, source, source_ref, valid_from)
SELECT c.code, c.level, c.parent_code, clean(c.name_fr), clean(c.name_fr), clean(c.name_ar), g.geom,
       ST_PointOnSurface(g.geom), 'COD-AB', c.ref, c.valid_on::date
FROM coverage c JOIN coverage_geom g USING (code);

-- --- Municipalités (OSM boundary=municipality) ------------------------------------------------
CREATE TABLE muni AS
SELECT CASE WHEN osm_id IS NOT NULL THEN 'OSM-R' || osm_id ELSE 'OSM-W' || osm_way_id END AS code,
       coalesce(clean(other_tags::hstore -> 'name:fr'), clean(other_tags::hstore -> 'name:en'),
                clean(other_tags::hstore -> 'int_name'), clean(name)) AS name_fr,
       coalesce(clean(other_tags::hstore -> 'name:en'), clean(other_tags::hstore -> 'name:fr'),
                clean(other_tags::hstore -> 'int_name'), clean(name)) AS name_en,
       coalesce(clean(other_tags::hstore -> 'name:ar'), clean(name)) AS name_ar,
       coalesce(osm_id, osm_way_id) AS ref,
       tidy(ST_SimplifyPreserveTopology(geom, :tol)) AS geom
FROM src_municipality
WHERE coalesce(clean(name), clean(other_tags::hstore -> 'name:ar'), clean(other_tags::hstore -> 'name:fr')) IS NOT NULL;

INSERT INTO area (code, level, parent_code, name_en, name_fr, name_ar, geom, centroid, source, source_ref)
SELECT m.code, 'MUNICIPALITY', g.code, m.name_en, m.name_fr, m.name_ar, m.geom, ST_PointOnSurface(m.geom),
       'OSM', 'relation/' || m.ref
FROM muni m
JOIN area g ON g.level = 'GOVERNORATE' AND ST_Contains(g.geom, ST_PointOnSurface(m.geom))
WHERE NOT ST_IsEmpty(m.geom);

-- --- Quartiers (OSM place=suburb|quarter|neighbourhood, mostly points) ------------------------
CREATE TABLE quartier AS
SELECT 'OSM-N' || osm_id AS code, 'node/' || osm_id AS ref, other_tags, name, NULL::geometry AS geom, geom AS pt
FROM src_quartier_pt
UNION ALL
SELECT CASE WHEN osm_id IS NOT NULL THEN 'OSM-R' || osm_id ELSE 'OSM-W' || osm_way_id END,
       CASE WHEN osm_id IS NOT NULL THEN 'relation/' || osm_id ELSE 'way/' || osm_way_id END,
       other_tags, name, tidy(ST_SimplifyPreserveTopology(geom, :tol)), ST_PointOnSurface(geom)
FROM src_quartier_poly;

INSERT INTO area (code, level, parent_code, name_en, name_fr, name_ar, geom, centroid, source, source_ref)
SELECT q.code, 'NEIGHBOURHOOD', coalesce(m.code, d.code),
       coalesce(clean(q.other_tags::hstore -> 'name:en'), clean(q.other_tags::hstore -> 'name:fr'), clean(q.name)),
       coalesce(clean(q.other_tags::hstore -> 'name:fr'), clean(q.other_tags::hstore -> 'name:en'), clean(q.name)),
       coalesce(clean(q.other_tags::hstore -> 'name:ar'), clean(q.name)),
       CASE WHEN q.geom IS NULL OR ST_IsEmpty(q.geom) THEN NULL ELSE q.geom END,
       ST_ReducePrecision(q.pt, :grid), 'OSM', q.ref
FROM quartier q
JOIN area d ON d.level = 'DELEGATION' AND ST_Contains(d.geom, q.pt)
LEFT JOIN LATERAL (
	SELECT code FROM area WHERE level = 'MUNICIPALITY' AND ST_Contains(geom, q.pt) ORDER BY ST_Area(geom) LIMIT 1
) m ON true
WHERE clean(q.name) IS NOT NULL;

-- --- Spatial cross-links ----------------------------------------------------------------------
-- governorate: the parent of a délégation, the containment of the centroid otherwise
UPDATE area SET gov_code = parent_code WHERE level = 'DELEGATION';
UPDATE area a SET gov_code = g.code
FROM area g
WHERE g.level = 'GOVERNORATE' AND a.level IN ('MUNICIPALITY', 'NEIGHBOURHOOD') AND ST_Contains(g.geom, a.centroid);

-- délégation of a municipality (≥ 90 %), or of a quartier (its point)
UPDATE area a SET del_code = d.code
FROM area d
WHERE d.level = 'DELEGATION' AND a.level = 'MUNICIPALITY'
  AND ST_Area(ST_Intersection(a.geom, d.geom)) >= 0.9 * ST_Area(a.geom);
UPDATE area a SET del_code = d.code
FROM area d
WHERE d.level = 'DELEGATION' AND a.level = 'NEIGHBOURHOOD' AND ST_Contains(d.geom, a.centroid);

-- municipality of a délégation (≥ 90 %), or of a quartier (its point, smallest municipality wins)
UPDATE area a SET muni_code = (
	SELECT m.code FROM area m
	WHERE m.level = 'MUNICIPALITY' AND ST_Intersects(a.geom, m.geom)
	  AND ST_Area(ST_Intersection(a.geom, m.geom)) >= 0.9 * ST_Area(a.geom)
	ORDER BY ST_Area(m.geom) LIMIT 1)
WHERE a.level = 'DELEGATION';
UPDATE area a SET muni_code = a.parent_code
FROM area p
WHERE a.level = 'NEIGHBOURHOOD' AND p.code = a.parent_code AND p.level = 'MUNICIPALITY';

-- --- Emit ------------------------------------------------------------------------------------
CREATE OR REPLACE FUNCTION lit(t text) RETURNS text LANGUAGE sql IMMUTABLE AS $$
	SELECT coalesce(quote_literal(t), 'NULL')
$$;
CREATE OR REPLACE FUNCTION wkt(g geometry) RETURNS text LANGUAGE sql IMMUTABLE AS $$
	SELECT CASE WHEN g IS NULL THEN 'NULL' ELSE 'ST_GeomFromText(''' || ST_AsText(g, 4) || ''', 4326)' END
$$;
CREATE OR REPLACE FUNCTION ref(code text) RETURNS text LANGUAGE sql IMMUTABLE AS $$
	SELECT CASE WHEN code IS NULL THEN 'NULL' ELSE '(SELECT id FROM admin_area WHERE code = ' || quote_literal(code) || ')' END
$$;

CREATE TABLE seed (ord serial, line text);
INSERT INTO seed (line) VALUES
	('-- GENERATED by infra/gazetteer/build.sh — do not edit by hand.'),
	('-- Governorates and délégations: OCHA COD-AB Tunisia (HDX), CC BY-IGO 3.0.'),
	('-- Municipalités and quartiers: © OpenStreetMap contributors, ODbL 1.0 (Geofabrik extract ' || :'osm_timestamp' || ').'),
	('-- Geometries simplified to ~50 m, 4 decimals. See infra/gazetteer/README.md.'),
	('');

INSERT INTO seed (line)
SELECT 'UPDATE admin_area SET geom = ' || wkt(geom) || ', centroid = ' || wkt(centroid)
       || ', source = ' || lit(source) || ', source_ref = ' || lit(source_ref)
       || ', valid_from = ' || lit(valid_from::text) || ' WHERE code = ' || lit(code) || ';'
FROM area WHERE level = 'GOVERNORATE' ORDER BY code;

INSERT INTO seed (line)
SELECT 'INSERT INTO admin_area (id, code, level, parent_id, name_en, name_fr, name_ar, geom, centroid, source, source_ref, valid_from) VALUES (gen_random_uuid(), '
       || lit(code) || ', ' || lit(level) || ', ' || ref(parent_code) || ', ' || lit(name_en) || ', '
       || lit(name_fr) || ', ' || lit(name_ar) || ', ' || wkt(geom) || ', ' || wkt(centroid) || ', '
       || lit(source) || ', ' || lit(source_ref) || ', ' || lit(valid_from::text) || ');'
FROM area WHERE level <> 'GOVERNORATE'
ORDER BY CASE level WHEN 'DELEGATION' THEN 1 WHEN 'MUNICIPALITY' THEN 2 ELSE 3 END, code;

INSERT INTO seed (line) VALUES ('');

INSERT INTO seed (line)
SELECT 'UPDATE admin_area SET governorate_id = ' || ref(gov_code) || ', delegation_id = ' || ref(del_code)
       || ', municipality_id = ' || ref(muni_code) || ' WHERE code = ' || lit(code) || ';'
FROM area WHERE level <> 'GOVERNORATE' AND (gov_code IS NOT NULL OR del_code IS NOT NULL OR muni_code IS NOT NULL)
ORDER BY code;

-- version = data sources + a hash of the content, used as the ETag of GET /areas/bundle
INSERT INTO seed (line)
SELECT E'\nUPDATE gazetteer_meta SET version = ' || lit('codab-2022-11-15.osm-' || left(:'osm_timestamp', 10)
       || '.' || left(md5(string_agg(line, E'\n' ORDER BY ord)), 8)) || ';'
FROM seed;
