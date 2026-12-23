CREATE TABLE user_guided_tour_progress (
    user_id UUID PRIMARY KEY,
    user_role VARCHAR(24) NOT NULL,
    status VARCHAR(40) NOT NULL DEFAULT 'NOT_STARTED'
        CHECK (status IN ('NOT_STARTED', 'GENERAL_DONE', 'ROLE_DONE_AWAITING_REWARD_COURSE', 'AWAITING_REDEMPTION_TOUR', 'COMPLETED')),
    general_completed_at TIMESTAMPTZ,
    role_tour_completed_at TIMESTAMPTZ,
    role_exercise_payload_json JSONB NOT NULL DEFAULT '{}'::jsonb,
    reward_course_id UUID,
    reward_event_id UUID,
    reward_granted_at TIMESTAMPTZ,
    redemption_tour_completed_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_guided_tour_status
    ON user_guided_tour_progress (status);

CREATE TABLE course_additional_tours (
    id UUID PRIMARY KEY,
    course_id UUID NOT NULL REFERENCES courses (id),
    title VARCHAR(200) NOT NULL,
    description TEXT,
    format VARCHAR(24) NOT NULL CHECK (format IN ('TEXT', 'VIDEO', 'PRESENTATION')),
    content_body TEXT,
    media_url VARCHAR(1024),
    order_index INT NOT NULL DEFAULT 0,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    deleted_at TIMESTAMPTZ,
    created_by UUID,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_course_additional_tours_course
    ON course_additional_tours (course_id, active, order_index);

CREATE TABLE course_additional_tour_completions (
    tour_id UUID NOT NULL REFERENCES course_additional_tours (id),
    user_id UUID NOT NULL,
    completed_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (tour_id, user_id)
);
