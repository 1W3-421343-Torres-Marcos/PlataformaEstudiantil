CREATE TABLE submission_ai_adjustments (
    submission_id UUID PRIMARY KEY,
    course_id UUID NOT NULL,
    student_user_id UUID NOT NULL,
    challenge_id UUID,
    base_xp_awarded INT,
    base_completed BOOLEAN NOT NULL DEFAULT FALSE,
    pending_modifier_pct DOUBLE PRECISION,
    pending_eval_event_id UUID,
    pending_metadata_json JSONB,
    applied_modifier_pct DOUBLE PRECISION,
    applied_xp_delta INT NOT NULL DEFAULT 0,
    model_id VARCHAR(128),
    model_version VARCHAR(64),
    rubric_version VARCHAR(32),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_submission_ai_adj_course_student
    ON submission_ai_adjustments (course_id, student_user_id);
