ALTER TABLE course_student_wallets
    ADD COLUMN IF NOT EXISTS last_ranking_zone VARCHAR(16) NOT NULL DEFAULT 'NEUTRAL';
