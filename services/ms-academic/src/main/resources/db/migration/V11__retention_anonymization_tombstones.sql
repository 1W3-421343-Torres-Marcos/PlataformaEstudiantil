-- F6.5: Tombstones de anonimizacion PII en db_academic (RF-NFR-01, RF-NFR-10, PAR-16)
CREATE TABLE academic_retention_tombstones (
    course_id UUID PRIMARY KEY,
    anon_tag VARCHAR(64) NOT NULL,
    reason TEXT NOT NULL,
    anonymized_roster_rows INT NOT NULL DEFAULT 0,
    anonymized_submissions INT NOT NULL DEFAULT 0,
    executed_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
