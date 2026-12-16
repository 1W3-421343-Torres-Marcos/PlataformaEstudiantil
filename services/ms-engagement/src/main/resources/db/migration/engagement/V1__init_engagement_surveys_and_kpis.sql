CREATE TABLE processed_events (
    event_id UUID PRIMARY KEY,
    event_type VARCHAR(128) NOT NULL,
    processed_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE user_engagement_projections (
    user_id UUID PRIMARY KEY,
    username VARCHAR(128),
    email VARCHAR(255),
    role VARCHAR(32),
    registered_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE course_engagement_projections (
    course_id UUID PRIMARY KEY,
    professor_id UUID,
    title VARCHAR(255) NOT NULL DEFAULT '',
    course_status VARCHAR(24) NOT NULL DEFAULT 'DRAFT',
    grades_confirmed BOOLEAN NOT NULL DEFAULT FALSE,
    enrolled_count INT NOT NULL DEFAULT 0,
    status_counts_json JSONB NOT NULL DEFAULT '{}'::jsonb,
    kpi_counters_json JSONB NOT NULL DEFAULT '{}'::jsonb,
    closed_at TIMESTAMPTZ,
    archived_at TIMESTAMPTZ,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE course_enrollments_projection (
    course_id UUID NOT NULL,
    student_user_id UUID NOT NULL,
    legajo VARCHAR(64),
    email VARCHAR(255),
    enrollment_status VARCHAR(32) NOT NULL DEFAULT 'VALIDATED',
    enrolled_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (course_id, student_user_id)
);

CREATE TABLE survey_periods (
    id UUID PRIMARY KEY,
    survey_kind VARCHAR(32) NOT NULL CHECK (survey_kind IN ('COURSE_CLOSING', 'PLATFORM_30D', 'PLATFORM_PERIOD')),
    target_scope_id VARCHAR(64) NOT NULL,
    title VARCHAR(255) NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    opens_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    closes_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_survey_period_kind_scope UNIQUE (survey_kind, target_scope_id)
);

CREATE TABLE survey_completions (
    id UUID PRIMARY KEY,
    survey_period_id UUID NOT NULL REFERENCES survey_periods (id),
    user_id UUID NOT NULL,
    status VARCHAR(16) NOT NULL CHECK (status IN ('COMPLETED', 'DECLINED')),
    recorded_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_survey_completion_period_user UNIQUE (survey_period_id, user_id)
);

CREATE INDEX idx_survey_completions_user
    ON survey_completions (user_id);

INSERT INTO survey_periods (id, survey_kind, target_scope_id, title, active, opens_at, created_at)
VALUES (
    '00000000-0000-4000-8000-00000000030d',
    'PLATFORM_30D',
    'PLATFORM_30D',
    'Encuesta CSAT de Plataforma (30 dias desde el alta)',
    TRUE,
    NOW(),
    NOW()
)
ON CONFLICT (survey_kind, target_scope_id) DO NOTHING;
