CREATE TABLE anonymous_survey_responses (
    id UUID PRIMARY KEY,
    survey_kind VARCHAR(32) NOT NULL CHECK (survey_kind IN ('COURSE_CLOSING', 'PLATFORM_30D', 'PLATFORM_PERIOD')),
    target_scope_id VARCHAR(64) NOT NULL,
    batch_window VARCHAR(16) NOT NULL,
    dim_1_score SMALLINT NOT NULL CHECK (dim_1_score BETWEEN 1 AND 5),
    dim_2_score SMALLINT NOT NULL CHECK (dim_2_score BETWEEN 1 AND 5),
    dim_3_score SMALLINT NOT NULL CHECK (dim_3_score BETWEEN 1 AND 5),
    comment_text TEXT
);

CREATE INDEX idx_anon_surveys_kind_scope
    ON anonymous_survey_responses (survey_kind, target_scope_id);
