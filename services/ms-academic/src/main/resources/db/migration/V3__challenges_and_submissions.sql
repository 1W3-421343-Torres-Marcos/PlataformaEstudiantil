CREATE TABLE challenges (
    id UUID PRIMARY KEY,
    author_user_id UUID NOT NULL,
    title VARCHAR(200) NOT NULL,
    statement_md TEXT NOT NULL,
    category VARCHAR(16) NOT NULL CHECK (category IN ('THEORETICAL', 'PRACTICAL')),
    subtype VARCHAR(32) NOT NULL,
    difficulty VARCHAR(16) NOT NULL CHECK (difficulty IN ('BASICO', 'MEDIO', 'AVANZADO')),
    mandatory BOOLEAN NOT NULL DEFAULT TRUE,
    max_retries INT NOT NULL DEFAULT 0 CHECK (max_retries >= 0),
    language_id INT,
    starter_code TEXT,
    theoretical_config JSONB NOT NULL DEFAULT '{}'::jsonb,
    test_cases JSONB NOT NULL DEFAULT '[]'::jsonb,
    is_life_recovery_pool BOOLEAN NOT NULL DEFAULT FALSE,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    deleted_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_challenges_active_category ON challenges (active, category, difficulty);

CREATE TABLE challenge_submissions (
    id UUID PRIMARY KEY,
    course_id UUID NOT NULL REFERENCES courses (id),
    challenge_id UUID NOT NULL REFERENCES challenges (id),
    student_user_id UUID NOT NULL,
    attempt_number INT NOT NULL,
    submission_type VARCHAR(16) NOT NULL CHECK (submission_type IN ('THEORETICAL', 'PRACTICAL')),
    source_code TEXT,
    language_id INT,
    theoretical_answer JSONB,
    status VARCHAR(24) NOT NULL CHECK (status IN ('PENDING', 'PASSED', 'FAILED', 'ERROR_SANDBOX')),
    passed_tests INT NOT NULL DEFAULT 0,
    total_tests INT NOT NULL DEFAULT 0,
    execution_time_ms INT,
    memory_kb INT,
    feedback_json JSONB NOT NULL DEFAULT '{}'::jsonb,
    life_lost BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_submissions_course_challenge_student
    ON challenge_submissions (course_id, challenge_id, student_user_id, attempt_number DESC);
