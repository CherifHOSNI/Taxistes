-- Phase 7: retention. WITHDRAWN and REMOVED reports are deleted some time after that decision, so the
-- report needs the date of its last status change. (The driver profiles of plan §9.13 move to V8.)
ALTER TABLE report ADD COLUMN status_changed_at timestamptz;

UPDATE report r
SET status_changed_at = COALESCE((SELECT max(a.created_at) FROM moderation_action a WHERE a.report_id = r.id),
                                 r.created_at);

ALTER TABLE report
    ALTER COLUMN status_changed_at SET NOT NULL,
    ALTER COLUMN status_changed_at SET DEFAULT now();

CREATE INDEX idx_report_closed ON report(status_changed_at) WHERE status IN ('WITHDRAWN', 'REMOVED');
-- reports that still carry an install hash or free text, for the yearly scrub
CREATE INDEX idx_report_identifiable ON report(created_at)
    WHERE anon_install_hash IS NOT NULL OR other_description IS NOT NULL;
