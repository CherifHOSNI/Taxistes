-- Removes what seed.sql added: seeded reports, then the seeded taxis nothing else refers to.
\set ON_ERROR_STOP on
BEGIN;
DELETE FROM report WHERE details @> '{"seed": true}';
DO $$
BEGIN
    IF to_regclass('dev_seed_taxi') IS NOT NULL THEN
        DELETE FROM taxi t USING dev_seed_taxi d
        WHERE t.id = d.id AND NOT EXISTS (SELECT 1 FROM report r WHERE r.taxi_id = t.id);
        DROP TABLE dev_seed_taxi;
    END IF;
END $$;
COMMIT;
