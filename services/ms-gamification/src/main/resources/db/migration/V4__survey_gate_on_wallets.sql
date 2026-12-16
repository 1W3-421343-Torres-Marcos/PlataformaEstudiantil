ALTER TABLE course_student_wallets
    ADD COLUMN IF NOT EXISTS survey_gate_satisfied BOOLEAN NOT NULL DEFAULT FALSE;
