-- F6.3: Desafios personalizados generados por LLM (RF-DES-05, PAR-02)
ALTER TABLE challenges
    ADD COLUMN is_llm_generated BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN owner_student_user_id UUID;

CREATE INDEX idx_challenges_llm_owner
    ON challenges (owner_student_user_id, created_at DESC)
    WHERE is_llm_generated = TRUE;
