-- F6.4: Roadmaps compartidos moderados (RF-CUR-03) y Modo Examen sincronico (RF-EXA-01)
CREATE TABLE shared_roadmap_templates (
    id UUID PRIMARY KEY,
    source_course_id UUID NOT NULL,
    proposed_by UUID NOT NULL,
    title VARCHAR(200) NOT NULL,
    description TEXT,
    snapshot_json JSONB NOT NULL DEFAULT '[]'::jsonb,
    status VARCHAR(24) NOT NULL DEFAULT 'PENDING_MODERATION',
    moderation_note TEXT,
    moderated_by UUID,
    moderated_at TIMESTAMPTZ,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT ck_shared_roadmap_status
        CHECK (status IN ('PENDING_MODERATION', 'APPROVED', 'REJECTED'))
);

CREATE INDEX idx_shared_roadmap_status ON shared_roadmap_templates (status, active, created_at DESC);

CREATE TABLE course_exams (
    id UUID PRIMARY KEY,
    course_id UUID NOT NULL,
    title VARCHAR(200) NOT NULL,
    description TEXT,
    starts_at TIMESTAMPTZ NOT NULL,
    ends_at TIMESTAMPTZ NOT NULL,
    challenge_ids_json JSONB NOT NULL DEFAULT '[]'::jsonb,
    created_by UUID NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT ck_course_exams_window CHECK (ends_at > starts_at)
);

CREATE INDEX idx_course_exams_course ON course_exams (course_id, active, starts_at ASC);

ALTER TABLE challenge_submissions
    ADD COLUMN exam_id UUID;

CREATE INDEX idx_challenge_submissions_exam
    ON challenge_submissions (exam_id)
    WHERE exam_id IS NOT NULL;
