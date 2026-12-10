ALTER TABLE student_course_xp_cache
    ADD COLUMN IF NOT EXISTS current_lives INT NOT NULL DEFAULT 3,
    ADD COLUMN IF NOT EXISTS recovery_required BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN IF NOT EXISTS active_recovery_challenge_id UUID;
