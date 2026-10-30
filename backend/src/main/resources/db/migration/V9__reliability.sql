-- Reliability of a report: low for an isolated anonymous report, higher when the reporter verified an e-mail,
-- declared an identity document, or when other people reported the same taxi for the same problem.
-- (The driver profiles of plan §9.13 move to V10.)

-- An identity document (CIN or student card) declared by an account. Only a keyed hash of the number is kept,
-- never the number: it is not verified, it only prevents one document from vouching for several accounts.
CREATE TABLE user_identity_document (
    user_id      uuid PRIMARY KEY REFERENCES app_user(id) ON DELETE CASCADE,
    doc_type     varchar(16)  NOT NULL CHECK (doc_type IN ('CIN', 'STUDENT_CARD')),
    doc_hash     varchar(128) NOT NULL UNIQUE,   -- HMAC(pepper, type + normalised number)
    declared_at  timestamptz  NOT NULL DEFAULT now()
);

-- corroboration looks for the same taxi and type around the same date
CREATE INDEX idx_report_taxi_type_occurred ON report(taxi_id, incident_type_code, occurred_at) WHERE taxi_id IS NOT NULL;

-- Computed when read, so it follows later reports, e-mail verification and account erasure.
--   +1 the reporter's account has a verified e-mail (user_recovery.email_hash is set only after the code)
--   +1 the reporter's account declared an identity document
--   +1 per other device (account or app install) that reported the same taxi and type within 30 days, at most +3
-- level: LOW (0 point), MEDIUM (1-2), HIGH (3+); weight 1, 2, 3 in the taxi summaries and the ranking.
-- One grouped self-join rather than a subquery per report: the ranking reads every report. Filter on report_id
-- or taxi_id (grouping columns, so the filter reaches the tables) to read a few.
CREATE VIEW report_reliability AS
SELECT s.report_id, s.taxi_id, s.points,
       CASE WHEN s.points >= 3 THEN 'HIGH' WHEN s.points >= 1 THEN 'MEDIUM' ELSE 'LOW' END AS level,
       CASE WHEN s.points >= 3 THEN 3 WHEN s.points >= 1 THEN 2 ELSE 1 END AS weight
FROM (
    SELECT r.id AS report_id, r.taxi_id,
           (CASE WHEN u.email_hash IS NOT NULL THEN 1 ELSE 0 END)
         + (CASE WHEN d.user_id IS NOT NULL THEN 1 ELSE 0 END)
         + LEAST(3, count(DISTINCT COALESCE(o.reporter_user_id::text, o.anon_install_hash))) AS points
    FROM report r
    LEFT JOIN user_recovery u ON u.user_id = r.reporter_user_id
    LEFT JOIN user_identity_document d ON d.user_id = r.reporter_user_id
    LEFT JOIN report o ON o.taxi_id = r.taxi_id
          AND o.incident_type_code = r.incident_type_code
          AND o.id <> r.id
          AND o.status IN ('PUBLISHED', 'PENDING')
          AND o.occurred_at BETWEEN r.occurred_at - interval '30 days' AND r.occurred_at + interval '30 days'
          AND COALESCE(o.reporter_user_id::text, o.anon_install_hash)
              IS DISTINCT FROM COALESCE(r.reporter_user_id::text, r.anon_install_hash)
    GROUP BY r.id, r.taxi_id, u.email_hash, d.user_id
) s;
