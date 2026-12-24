-- F6.5: Politica de retencion 5 anios (PAR-16), preaviso PAR-17 y tombstones anti-resurreccion (RF-NFR-01, RF-NFR-10)
CREATE TABLE course_retention_records (
    course_id UUID PRIMARY KEY,
    archived_at TIMESTAMPTZ NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    status VARCHAR(24) NOT NULL DEFAULT 'ACTIVE_RETENTION',
    warning_sent_at TIMESTAMPTZ,
    decided_by UUID,
    decided_at TIMESTAMPTZ,
    decision_note TEXT,
    extended_until TIMESTAMPTZ,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT ck_course_retention_status
        CHECK (status IN ('ACTIVE_RETENTION', 'PENDING_DECISION', 'EXTENDED', 'ANONYMIZED'))
);

CREATE INDEX idx_course_retention_status_expires
    ON course_retention_records (status, expires_at);

CREATE TABLE retention_tombstones (
    course_id UUID PRIMARY KEY,
    anonymized_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    decided_by UUID NOT NULL,
    reason TEXT NOT NULL
);
