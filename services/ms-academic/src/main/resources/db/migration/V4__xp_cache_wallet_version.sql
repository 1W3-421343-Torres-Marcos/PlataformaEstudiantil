ALTER TABLE student_course_xp_cache
    ADD COLUMN IF NOT EXISTS wallet_version BIGINT NOT NULL DEFAULT 0;
