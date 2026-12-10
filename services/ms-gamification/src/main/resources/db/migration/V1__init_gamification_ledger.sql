CREATE TABLE processed_events (
    event_id UUID PRIMARY KEY,
    event_type VARCHAR(128) NOT NULL,
    processed_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE course_gamification_configs (
    course_id UUID PRIMARY KEY,
    professor_id UUID,
    course_title VARCHAR(255) NOT NULL DEFAULT '',
    course_status VARCHAR(24) NOT NULL DEFAULT 'DRAFT',
    custom_level_thresholds_json JSONB,
    grades_confirmed BOOLEAN NOT NULL DEFAULT FALSE,
    confirmed_by UUID,
    confirmed_at TIMESTAMPTZ,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE course_mandatory_challenges (
    course_id UUID NOT NULL,
    challenge_id UUID NOT NULL,
    PRIMARY KEY (course_id, challenge_id)
);

CREATE TABLE course_student_wallets (
    id UUID PRIMARY KEY,
    course_id UUID NOT NULL,
    student_user_id UUID NOT NULL,
    legajo VARCHAR(64),
    email VARCHAR(255),
    total_xp INT NOT NULL DEFAULT 0,
    available_coins INT NOT NULL DEFAULT 0,
    blocked_coins INT NOT NULL DEFAULT 0,
    current_lives INT NOT NULL DEFAULT 3,
    max_lives INT NOT NULL DEFAULT 3,
    historical_lives_lost INT NOT NULL DEFAULT 0,
    completed_challenges_count INT NOT NULL DEFAULT 0,
    badges_count INT NOT NULL DEFAULT 0,
    recovery_required BOOLEAN NOT NULL DEFAULT FALSE,
    wallet_version BIGINT NOT NULL DEFAULT 0,
    final_academic_status VARCHAR(32),
    final_status_confirmed_by UUID,
    final_status_confirmed_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_gamif_wallet_course_student UNIQUE (course_id, student_user_id)
);

CREATE INDEX idx_gamif_wallets_course_xp
    ON course_student_wallets (course_id, total_xp DESC);

CREATE TABLE wallet_ledger (
    id UUID PRIMARY KEY,
    course_id UUID NOT NULL,
    student_user_id UUID NOT NULL,
    source_event_id UUID NOT NULL,
    entry_type VARCHAR(64) NOT NULL,
    xp_delta INT NOT NULL DEFAULT 0,
    coins_delta INT NOT NULL DEFAULT 0,
    blocked_coins_delta INT NOT NULL DEFAULT 0,
    xp_balance_after INT NOT NULL,
    coins_balance_after INT NOT NULL,
    reference_id UUID,
    metadata_json JSONB NOT NULL DEFAULT '{}'::jsonb,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_wallet_ledger_source_event_type UNIQUE (source_event_id, entry_type)
);

CREATE INDEX idx_wallet_ledger_course_student_created
    ON wallet_ledger (course_id, student_user_id, created_at DESC);

CREATE TABLE student_completed_challenges (
    id UUID PRIMARY KEY,
    course_id UUID NOT NULL,
    student_user_id UUID NOT NULL,
    challenge_id UUID NOT NULL,
    completed_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_student_completed_challenge UNIQUE (course_id, student_user_id, challenge_id)
);

CREATE TABLE course_closure_audit (
    id UUID PRIMARY KEY,
    course_id UUID NOT NULL,
    actor_user_id UUID NOT NULL,
    action VARCHAR(64) NOT NULL,
    summary_json JSONB NOT NULL DEFAULT '{}'::jsonb,
    correlation_id VARCHAR(128),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
