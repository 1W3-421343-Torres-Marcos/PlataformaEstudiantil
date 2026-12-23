ALTER TABLE roadmap_sections
    ADD COLUMN pos_x DOUBLE PRECISION NOT NULL DEFAULT 0,
    ADD COLUMN pos_y DOUBLE PRECISION NOT NULL DEFAULT 0,
    ADD COLUMN unlock_rule_type VARCHAR(24) NOT NULL DEFAULT 'XP_THRESHOLD',
    ADD COLUMN unlock_badge_code VARCHAR(64),
    ADD COLUMN unlock_challenge_id UUID,
    ADD COLUMN unlock_date TIMESTAMPTZ,
    ADD COLUMN unlock_rules_json JSONB NOT NULL DEFAULT '[]'::jsonb;

ALTER TABLE roadmap_sections
    ADD CONSTRAINT ck_roadmap_sections_unlock_rule_type
        CHECK (unlock_rule_type IN ('XP_THRESHOLD', 'BADGE', 'CHALLENGE', 'DATE', 'COMPOSITE_ALL'));

ALTER TABLE roadmap_nodes
    ADD COLUMN pos_x DOUBLE PRECISION NOT NULL DEFAULT 0,
    ADD COLUMN pos_y DOUBLE PRECISION NOT NULL DEFAULT 0;

CREATE TABLE roadmap_edges (
    id UUID PRIMARY KEY,
    course_id UUID NOT NULL REFERENCES courses (id),
    source_section_id UUID NOT NULL REFERENCES roadmap_sections (id),
    target_section_id UUID NOT NULL REFERENCES roadmap_sections (id),
    active BOOLEAN NOT NULL DEFAULT TRUE,
    deleted_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT ck_roadmap_edge_no_self_loop CHECK (source_section_id <> target_section_id)
);

CREATE UNIQUE INDEX uq_roadmap_edges_active
    ON roadmap_edges (course_id, source_section_id, target_section_id)
    WHERE active = TRUE;

CREATE INDEX idx_roadmap_edges_course_active
    ON roadmap_edges (course_id, active);

CREATE TABLE student_course_badge_cache (
    course_id UUID NOT NULL REFERENCES courses (id),
    student_user_id UUID NOT NULL,
    badge_code VARCHAR(64) NOT NULL,
    awarded_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (course_id, student_user_id, badge_code)
);
