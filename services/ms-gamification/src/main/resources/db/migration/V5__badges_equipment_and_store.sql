CREATE TABLE badge_definitions (
    code VARCHAR(64) PRIMARY KEY,
    course_id UUID,
    name VARCHAR(120) NOT NULL,
    description TEXT NOT NULL,
    icon_key VARCHAR(48) NOT NULL,
    category VARCHAR(32) NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

INSERT INTO badge_definitions (code, course_id, name, description, icon_key, category, active)
VALUES
    ('ONBOARDING_PIONEER', NULL, 'Pionero de Onboarding', 'Completó el Guided Tour obligatorio en el curso.', 'compass', 'ONBOARDING', TRUE),
    ('FIRST_BLOOD_SOLVER', NULL, 'Primer Desafío', 'Aprobó su primer desafío del curso.', 'zap', 'PROGRESS', TRUE),
    ('STREAK_5_CHALLENGES', NULL, 'Racha de 5', 'Completó 5 desafíos dentro del mismo curso.', 'flame', 'MASTERY', TRUE),
    ('ZERO_LOSS_STREAK', NULL, 'Invicto', 'Completó al menos 3 desafíos sin perder vidas.', 'shield', 'MASTERY', TRUE),
    ('CLEAN_CODE_GUARDIAN', NULL, 'Guardián de Código Limpio', 'Distinción otorgada por el docente por calidad técnica.', 'award', 'MENTOR', TRUE)
ON CONFLICT (code) DO NOTHING;

CREATE TABLE student_course_badges (
    id UUID PRIMARY KEY,
    course_id UUID NOT NULL,
    student_user_id UUID NOT NULL,
    badge_code VARCHAR(64) NOT NULL REFERENCES badge_definitions (code),
    featured BOOLEAN NOT NULL DEFAULT FALSE,
    awarded_by UUID,
    awarded_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_student_course_badge UNIQUE (course_id, student_user_id, badge_code)
);

CREATE INDEX idx_student_course_badges_lookup
    ON student_course_badges (course_id, student_user_id);

CREATE TABLE student_course_equipment (
    id UUID PRIMARY KEY,
    course_id UUID NOT NULL,
    student_user_id UUID NOT NULL,
    equipment_type VARCHAR(32) NOT NULL CHECK (equipment_type IN ('LIFE_SHIELD')),
    status VARCHAR(24) NOT NULL CHECK (status IN ('OWNED', 'EQUIPPED', 'CONSUMED')),
    purchased_ledger_id UUID REFERENCES wallet_ledger (id),
    equipped_at TIMESTAMPTZ,
    consumed_at TIMESTAMPTZ,
    consumed_challenge_id UUID,
    consumed_event_id UUID,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_student_course_equipment_lookup
    ON student_course_equipment (course_id, student_user_id, status);
