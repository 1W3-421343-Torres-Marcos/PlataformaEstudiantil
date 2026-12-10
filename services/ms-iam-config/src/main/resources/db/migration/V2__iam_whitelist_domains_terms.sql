CREATE TABLE professor_whitelist (
    id UUID PRIMARY KEY,
    email VARCHAR(255) NOT NULL UNIQUE,
    added_by UUID,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    deleted_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_professor_whitelist_active ON professor_whitelist (active);

CREATE TABLE allowed_student_domains (
    id UUID PRIMARY KEY,
    domain VARCHAR(128) NOT NULL UNIQUE,
    added_by UUID,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    deleted_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_allowed_student_domains_active ON allowed_student_domains (active);

INSERT INTO allowed_student_domains (id, domain, active)
VALUES
    ('10000000-0000-0000-0000-000000000001', 'codepath.edu.ar', TRUE),
    ('10000000-0000-0000-0000-000000000002', 'utn.edu.ar', TRUE);

CREATE TABLE terms_acceptances (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES users (id),
    terms_version VARCHAR(32) NOT NULL,
    accepted_points JSONB NOT NULL,
    accepted_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_terms_acceptances_user ON terms_acceptances (user_id, accepted_at DESC);
