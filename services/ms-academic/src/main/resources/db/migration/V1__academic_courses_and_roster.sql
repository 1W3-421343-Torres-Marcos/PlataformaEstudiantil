CREATE TABLE courses (
    id UUID PRIMARY KEY,
    code VARCHAR(64),
    title VARCHAR(200) NOT NULL,
    description TEXT,
    template_code VARCHAR(64),
    professor_id UUID NOT NULL,
    status VARCHAR(16) NOT NULL CHECK (status IN ('DRAFT', 'ACTIVE', 'ARCHIVED')),
    invite_code VARCHAR(32) NOT NULL UNIQUE,
    invite_code_rotated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    active BOOLEAN NOT NULL DEFAULT TRUE,
    deleted_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    archived_at TIMESTAMPTZ
);

CREATE INDEX idx_courses_professor_active ON courses (professor_id, active);
CREATE INDEX idx_courses_status ON courses (status);

CREATE TABLE course_roster_entries (
    id UUID PRIMARY KEY,
    course_id UUID NOT NULL REFERENCES courses (id),
    legajo VARCHAR(64) NOT NULL,
    email VARCHAR(255) NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    deleted_at TIMESTAMPTZ,
    created_by UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE UNIQUE INDEX uq_roster_course_legajo_active
    ON course_roster_entries (course_id, LOWER(legajo))
    WHERE active = TRUE;

CREATE UNIQUE INDEX uq_roster_course_email_active
    ON course_roster_entries (course_id, LOWER(email))
    WHERE active = TRUE;

CREATE INDEX idx_roster_course_active ON course_roster_entries (course_id, active);

CREATE TABLE course_enrollments (
    id UUID PRIMARY KEY,
    course_id UUID NOT NULL REFERENCES courses (id),
    student_user_id UUID NOT NULL,
    legajo VARCHAR(64) NOT NULL,
    email VARCHAR(255) NOT NULL,
    status VARCHAR(24) NOT NULL CHECK (status IN ('VALIDATED', 'PENDING_ROSTER', 'EXCEPTION_GRANTED', 'REJECTED')),
    exception_reason TEXT,
    exception_granted_by UUID,
    exception_granted_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (course_id, student_user_id)
);

CREATE INDEX idx_enrollments_course_status ON course_enrollments (course_id, status);

CREATE TABLE roster_audit_logs (
    id UUID PRIMARY KEY,
    course_id UUID NOT NULL REFERENCES courses (id),
    actor_user_id UUID NOT NULL,
    actor_role VARCHAR(16) NOT NULL,
    student_user_id UUID,
    action VARCHAR(64) NOT NULL,
    reason TEXT,
    correlation_id VARCHAR(64),
    details JSONB NOT NULL DEFAULT '{}'::jsonb,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_roster_audit_course ON roster_audit_logs (course_id, created_at DESC);
CREATE INDEX idx_roster_audit_action ON roster_audit_logs (action, created_at DESC);

CREATE TABLE processed_events (
    event_id UUID PRIMARY KEY,
    event_type VARCHAR(128) NOT NULL,
    processed_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
