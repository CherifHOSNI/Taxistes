-- Two warnings of Supabase's security advisor, fixed everywhere (they hold for any PostgreSQL):
-- the view runs with the rights of whoever queries it, not of its owner (the API owns the tables and reads the
-- view, so nothing changes for it), and the search function no longer depends on the caller's search_path
-- (everything it uses outside pg_catalog is already schema-qualified).
ALTER VIEW report_reliability SET (security_invoker = true);
ALTER FUNCTION taxistes_search_key(text) SET search_path = '';
