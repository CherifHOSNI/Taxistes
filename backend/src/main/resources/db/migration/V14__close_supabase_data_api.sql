-- Supabase publishes the `public` schema over its REST/GraphQL "Data API" to the roles `anon` and `authenticated`,
-- and grants them every new table by default: with the project's public key anyone could read reports, accounts
-- and logs. Only this API (Flyway's role) may touch the data, so take everything back from those roles.
-- On a database without them (local Docker, Testcontainers) this does nothing. Also switch the Data API off in
-- the Supabase dashboard (infra/prod/README.md); this migration is the second lock.
DO $$
DECLARE
	r text;
BEGIN
	FOREACH r IN ARRAY ARRAY['anon', 'authenticated'] LOOP
		IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = r) THEN
			EXECUTE format('REVOKE ALL ON ALL TABLES IN SCHEMA public FROM %I', r);
			EXECUTE format('REVOKE ALL ON ALL SEQUENCES IN SCHEMA public FROM %I', r);
			EXECUTE format('REVOKE ALL ON ALL FUNCTIONS IN SCHEMA public FROM %I', r);
			EXECUTE format('ALTER DEFAULT PRIVILEGES IN SCHEMA public REVOKE ALL ON TABLES FROM %I', r);
			EXECUTE format('ALTER DEFAULT PRIVILEGES IN SCHEMA public REVOKE ALL ON SEQUENCES FROM %I', r);
			EXECUTE format('ALTER DEFAULT PRIVILEGES IN SCHEMA public REVOKE ALL ON FUNCTIONS FROM %I', r);
			EXECUTE format('REVOKE ALL ON SCHEMA public FROM %I', r);
		END IF;
	END LOOP;
END
$$;
