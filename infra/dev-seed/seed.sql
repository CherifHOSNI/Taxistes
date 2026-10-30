-- Demo data for a development database: :n reports (default 100 000) around the main Tunisian cities,
-- on ~6 000 taxis, positive and negative. Never run this against production.
-- Every seeded report carries details = {"seed": true}; seeded taxis are listed in dev_seed_taxi.
-- Run through seed.sh, which also offers --clean.
\set ON_ERROR_STOP on
\if :{?n}
\else
  \set n 100000
\endif

BEGIN;

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM incident_type WHERE code = 'GOOD_DRIVING') THEN
        RAISE EXCEPTION 'Start the backend once first so that Flyway applies V8 (positive report types)';
    END IF;
END $$;

-- ---------------------------------------------------------------------------------------------
-- Cities: centre, spread (km) and weight (share of reports and taxis)
-- ---------------------------------------------------------------------------------------------
CREATE TEMP TABLE seed_city (name text PRIMARY KEY, lat float8, lon float8, radius_km float8, weight int);
INSERT INTO seed_city VALUES
    ('Tunis',        36.8065, 10.1815, 6.0, 30),
    ('Ariana',       36.8625, 10.1956, 4.0,  8),
    ('Ben Arous',    36.7531, 10.2189, 4.0,  7),
    ('La Marsa',     36.8782, 10.3247, 3.0,  4),
    ('Manouba',      36.8100, 10.0975, 3.0,  3),
    ('Sfax',         34.7406, 10.7603, 6.0, 14),
    ('Sousse',       35.8256, 10.6084, 5.0, 10),
    ('Monastir',     35.7643, 10.8113, 3.0,  4),
    ('Mahdia',       35.5047, 11.0622, 3.0,  3),
    ('Kairouan',     35.6781, 10.0963, 4.0,  5),
    ('Bizerte',      37.2744,  9.8739, 4.0,  5),
    ('Nabeul',       36.4561, 10.7376, 3.0,  4),
    ('Hammamet',     36.4000, 10.6167, 3.0,  3),
    ('Gabès',        33.8815, 10.0982, 4.0,  4),
    ('Gafsa',        34.4250,  8.7842, 3.0,  3),
    ('Médenine',     33.3549, 10.5055, 3.0,  2),
    ('Djerba',       33.8754, 10.8576, 4.0,  3),
    ('Kasserine',    35.1676,  8.8365, 3.0,  2),
    ('Béja',         36.7256,  9.1817, 3.0,  2),
    ('Jendouba',     36.5011,  8.7802, 3.0,  2),
    ('Le Kef',       36.1742,  8.7049, 2.5,  2),
    ('Sidi Bouzid',  35.0382,  9.4849, 2.5,  2),
    ('Siliana',      36.0849,  9.3708, 2.0,  1),
    ('Zaghouan',     36.4029, 10.1429, 2.0,  1),
    ('Tozeur',       33.9197,  8.1335, 2.0,  1),
    ('Kébili',       33.7044,  8.9690, 2.0,  1),
    ('Tataouine',    32.9297, 10.4518, 2.0,  1);

ALTER TABLE seed_city ADD COLUMN cum_from float8, ADD COLUMN cum_to float8;
UPDATE seed_city c SET cum_from = s.cum - c.weight, cum_to = s.cum
FROM (SELECT name, sum(weight) OVER (ORDER BY name) AS cum FROM seed_city) s WHERE s.name = c.name;
UPDATE seed_city SET cum_from = cum_from / (SELECT sum(weight) FROM seed_city),
                     cum_to   = cum_to   / (SELECT sum(weight) FROM seed_city);

-- ---------------------------------------------------------------------------------------------
-- Report types and their weights; positive ones go to good taxis
-- ---------------------------------------------------------------------------------------------
CREATE TEMP TABLE seed_type (code text, positive boolean, weight int, cum_from float8, cum_to float8);
INSERT INTO seed_type (code, positive, weight) VALUES
    ('REFUSED_TO_STOP', false, 20), ('REFUSED_DESTINATION', false, 18), ('METER_OFF_OVERCHARGE', false, 20),
    ('VERBAL_ABUSE', false, 10), ('HARASSMENT', false, 4), ('DANGEROUS_DRIVING', false, 12),
    ('ACCIDENT', false, 3), ('SMOKING', false, 10), ('OTHER', false, 3),
    ('GOOD_DRIVING', true, 30), ('FAIR_FARE', true, 25), ('COURTEOUS', true, 25), ('CLEAN_TAXI', true, 10),
    ('HELPFUL', true, 10);
UPDATE seed_type t SET cum_from = (s.cum - t.weight)::float8 / s.total, cum_to = s.cum::float8 / s.total
FROM (SELECT code, sum(weight) OVER (PARTITION BY positive ORDER BY code) AS cum,
             sum(weight) OVER (PARTITION BY positive) AS total
      FROM seed_type) s
WHERE s.code = t.code;

-- ---------------------------------------------------------------------------------------------
-- Taxis: 40 per weight unit, each with a "quality" (chance that a report about it is positive)
-- ---------------------------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS dev_seed_taxi (id uuid PRIMARY KEY, city text NOT NULL, quality float8 NOT NULL);

CREATE TEMP TABLE seed_new_taxi AS
SELECT gen_random_uuid() AS id, c.name AS city,
       -- most taxis are average, a few very good or very bad
       least(1, greatest(0, 0.45 + (random() + random() + random() - 1.5) * 0.45)) AS quality,
       (100 + floor(random() * 160))::int AS series,
       (1 + floor(random() * 9999))::int AS num,
       (1 + floor(random() * 2500))::int AS taxi_number,
       (SELECT g.id FROM admin_area g
        WHERE g.level = 'GOVERNORATE' AND ST_Contains(g.geom, ST_SetSRID(ST_MakePoint(c.lon, c.lat), 4326))) AS governorate_id
FROM seed_city c, generate_series(1, c.weight * 40);

WITH inserted AS (
    INSERT INTO taxi (id, plate_normalized, taxi_number, governorate_id, first_seen_at, report_count)
    SELECT id, series || 'TU' || num, taxi_number::text, governorate_id, now() - interval '400 days', 0
    FROM seed_new_taxi
    ON CONFLICT DO NOTHING
    RETURNING id
)
INSERT INTO dev_seed_taxi (id, city, quality)
SELECT t.id, t.city, t.quality FROM seed_new_taxi t JOIN inserted i ON i.id = t.id;

CREATE TEMP TABLE seed_city_taxis AS
SELECT d.city, array_agg(d.id ORDER BY random()) AS ids FROM dev_seed_taxi d
JOIN seed_new_taxi n ON n.id = d.id
GROUP BY d.city;

-- ---------------------------------------------------------------------------------------------
-- Areas cut into small pieces: point-in-polygon tests on the detailed boundaries are otherwise slow
-- ---------------------------------------------------------------------------------------------
CREATE TEMP TABLE seed_area AS
SELECT id, level, code, ST_Area(geom) AS area, ST_Subdivide(geom, 64) AS geom
FROM admin_area
WHERE level IN ('GOVERNORATE', 'DELEGATION', 'MUNICIPALITY') AND geom IS NOT NULL;
CREATE INDEX ON seed_area USING GIST (geom);
ANALYZE seed_area;

-- ---------------------------------------------------------------------------------------------
-- Candidate points around each city (denser near the centre), kept only on land
-- ---------------------------------------------------------------------------------------------
CREATE TEMP TABLE seed_point AS
SELECT c.name AS city,
       c.lat + p.dist * cos(p.angle) / 111.32 AS lat,
       c.lon + p.dist * sin(p.angle) / (111.32 * cos(radians(c.lat))) AS lon
FROM (
    SELECT random() AS r_city, 2 * pi() * random() AS angle, random() AS r_dist
    FROM generate_series(1, (:n * 1.5)::int)
) r
JOIN seed_city c ON r.r_city >= c.cum_from AND r.r_city < c.cum_to
CROSS JOIN LATERAL (SELECT r.angle, c.radius_km * power(r.r_dist, 0.8) AS dist) p;

CREATE TEMP TABLE seed_report AS
SELECT gen_random_uuid() AS id, p.city,
       ST_SetSRID(ST_MakePoint(p.lon, p.lat), 4326) AS raw_point,
       random() AS r_taxi, random() AS r_pick, random() AS r_type, random() AS r_mode, random() AS r_when,
       random() AS r_status, random() AS r_lang, random() AS r_platform, random() AS r_device
FROM seed_point p
WHERE EXISTS (SELECT 1 FROM seed_area g
              WHERE g.level = 'GOVERNORATE' AND ST_Contains(g.geom, ST_SetSRID(ST_MakePoint(p.lon, p.lat), 4326)))
LIMIT :n;

-- taxi: 85 % of reports name one; a few taxis of each city get most of the reports
ALTER TABLE seed_report ADD COLUMN taxi_id uuid, ADD COLUMN positive boolean, ADD COLUMN type_code text,
    ADD COLUMN mode text, ADD COLUMN location geometry(Point, 4326), ADD COLUMN occurred_at timestamptz;
UPDATE seed_report r SET taxi_id = t.ids[1 + floor(power(r.r_pick, 1.3) * array_length(t.ids, 1))::int]
FROM seed_city_taxis t
WHERE t.city = r.city AND r.r_taxi < 0.85;

-- polarity follows the taxi's quality; praise always names a taxi
UPDATE seed_report r SET positive = (r.taxi_id IS NOT NULL AND random() < d.quality * 0.8)
FROM (SELECT id, quality FROM dev_seed_taxi) d WHERE d.id = r.taxi_id;
UPDATE seed_report SET positive = false WHERE positive IS NULL;
UPDATE seed_report r SET type_code = t.code
FROM seed_type t WHERE t.positive = r.positive AND r.r_type >= t.cum_from AND r.r_type < t.cum_to;
UPDATE seed_report SET type_code = CASE WHEN positive THEN 'GOOD_DRIVING' ELSE 'OTHER' END WHERE type_code IS NULL;

-- location: 15 % exact pin, 70 % ~100 m grid, 15 % area only
UPDATE seed_report SET mode = CASE WHEN r_mode < 0.15 THEN 'EXACT' WHEN r_mode < 0.85 THEN 'APPROXIMATE' ELSE 'AREA' END;
UPDATE seed_report SET location = CASE mode
    WHEN 'EXACT' THEN raw_point
    WHEN 'APPROXIMATE' THEN ST_SetSRID(ST_MakePoint(round(ST_X(raw_point)::numeric, 3)::float8,
                                                    round(ST_Y(raw_point)::numeric, 3)::float8), 4326)
    END;

-- over the last year, more of them recently
UPDATE seed_report SET occurred_at = now() - power(r_when, 1.4) * interval '365 days' - interval '1 hour';

-- ---------------------------------------------------------------------------------------------
-- Insert, placed in the gazetteer the way the API places them
-- ---------------------------------------------------------------------------------------------
INSERT INTO report (id, reporter_user_id, anon_install_hash, taxi_id, raw_taxi_number, raw_plate,
                    incident_type_code, other_description, details, occurred_at, created_at, location,
                    location_mode, area_id, governorate_id, delegation_id, municipality_id, status,
                    status_changed_at, language, client_platform, attestation_result)
SELECT r.id, NULL,
       'seed-device-' || floor(r.r_device * 25000)::int,
       r.taxi_id,
       t.taxi_number,
       CASE WHEN t.id IS NULL THEN NULL
            WHEN r.r_lang < 0.4 THEN regexp_replace(t.plate_normalized, 'TU', ' تونس ')
            ELSE regexp_replace(t.plate_normalized, 'TU', ' TU ') END,
       r.type_code,
       CASE WHEN r.type_code = 'OTHER' THEN 'Données de démonstration' END,
       '{"seed": true}'::jsonb,
       r.occurred_at,
       least(now(), r.occurred_at + random() * interval '3 hours'),
       r.location,
       r.mode,
       coalesce(pl.municipality_id, pl.delegation_id, pl.governorate_id),
       pl.governorate_id, pl.delegation_id, pl.municipality_id,
       CASE WHEN r.r_status < 0.96 THEN 'PUBLISHED' ELSE 'PENDING' END,
       least(now(), r.occurred_at + interval '3 hours'),
       CASE WHEN r.r_lang < 0.4 THEN 'ar-TN' WHEN r.r_lang < 0.9 THEN 'fr' ELSE 'en' END,
       CASE WHEN r.r_platform < 0.55 THEN 'ANDROID' WHEN r.r_platform < 0.85 THEN 'IOS' ELSE 'WEB' END,
       CASE WHEN r.r_platform < 0.55 THEN 'PLAY_VERIFIED' WHEN r.r_platform < 0.85 THEN 'APP_ATTEST_VERIFIED'
            ELSE 'CAPTCHA_ONLY' END
FROM seed_report r
LEFT JOIN taxi t ON t.id = r.taxi_id
CROSS JOIN LATERAL (
    SELECT (SELECT g.id FROM seed_area g WHERE g.level = 'GOVERNORATE' AND ST_Contains(g.geom, r.raw_point) LIMIT 1) AS governorate_id,
           (SELECT d.id FROM seed_area d WHERE d.level = 'DELEGATION' AND ST_Contains(d.geom, r.raw_point) LIMIT 1) AS delegation_id,
           (SELECT m.id FROM seed_area m WHERE m.level = 'MUNICIPALITY' AND ST_Contains(m.geom, r.raw_point)
            ORDER BY m.area, m.code LIMIT 1) AS municipality_id
) pl;

UPDATE taxi t SET report_count = c.cnt
FROM (SELECT taxi_id, count(*) AS cnt FROM report WHERE status IN ('PENDING', 'PUBLISHED') AND taxi_id IS NOT NULL
      GROUP BY taxi_id) c
WHERE c.taxi_id = t.id AND t.id IN (SELECT id FROM dev_seed_taxi);

COMMIT;

ANALYZE report;
ANALYZE taxi;

SELECT count(*) AS seeded_reports,
       count(*) FILTER (WHERE incident_type_code IN (SELECT code FROM incident_type WHERE polarity = 'POSITIVE')) AS positive,
       count(DISTINCT taxi_id) AS taxis
FROM report WHERE details @> '{"seed": true}';
