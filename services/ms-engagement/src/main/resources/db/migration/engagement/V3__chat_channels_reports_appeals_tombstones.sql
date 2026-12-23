CREATE TABLE chat_channels (
    id UUID PRIMARY KEY,
    course_id UUID NOT NULL,
    channel_type VARCHAR(24) NOT NULL CHECK (channel_type IN ('GROUP_ACADEMIC', 'GROUP_SOCIAL', 'DM_ACADEMIC', 'DM_SOCIAL')),
    collection_name VARCHAR(24) NOT NULL CHECK (collection_name IN ('chat_social', 'chat_academic')),
    title VARCHAR(160) NOT NULL,
    participant_a_id UUID,
    participant_b_id UUID,
    last_sequence_number BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    active BOOLEAN NOT NULL DEFAULT TRUE
);

CREATE INDEX idx_chat_channels_course
    ON chat_channels (course_id, channel_type);

CREATE UNIQUE INDEX uq_chat_channel_group
    ON chat_channels (course_id, channel_type)
    WHERE channel_type IN ('GROUP_ACADEMIC', 'GROUP_SOCIAL');

CREATE TABLE chat_moderation_appeals (
    id UUID PRIMARY KEY,
    course_id UUID NOT NULL,
    channel_id UUID NOT NULL REFERENCES chat_channels (id),
    message_id VARCHAR(64) NOT NULL,
    collection_name VARCHAR(24) NOT NULL CHECK (collection_name IN ('chat_social', 'chat_academic')),
    author_user_id UUID NOT NULL,
    reason TEXT NOT NULL,
    status VARCHAR(24) NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN', 'APPROVED', 'REJECTED')),
    resolution_note TEXT,
    resolved_by UUID,
    resolved_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_chat_appeals_course_status
    ON chat_moderation_appeals (course_id, status, created_at);

CREATE TABLE chat_message_reports (
    id UUID PRIMARY KEY,
    course_id UUID NOT NULL,
    channel_id UUID NOT NULL REFERENCES chat_channels (id),
    message_id VARCHAR(64) NOT NULL,
    collection_name VARCHAR(24) NOT NULL CHECK (collection_name IN ('chat_social', 'chat_academic')),
    sequence_number BIGINT NOT NULL,
    reporter_user_id UUID NOT NULL,
    reason TEXT NOT NULL,
    status VARCHAR(24) NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN', 'RESOLVED_KEEP', 'RESOLVED_REMOVE')),
    resolution_note TEXT,
    resolved_by UUID,
    resolved_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_chat_reports_course_status
    ON chat_message_reports (course_id, status, created_at);

CREATE TABLE chat_purge_tombstones (
    id UUID PRIMARY KEY,
    course_id UUID NOT NULL,
    channel_id UUID NOT NULL,
    purged_message_id VARCHAR(64) NOT NULL UNIQUE,
    sequence_number BIGINT NOT NULL,
    purged_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_chat_purge_tombstones_course
    ON chat_purge_tombstones (course_id, channel_id);

CREATE TABLE chat_purge_audits (
    id UUID PRIMARY KEY,
    course_id UUID NOT NULL,
    trigger_reason VARCHAR(48) NOT NULL,
    purged_count BIGINT NOT NULL,
    retained_count BIGINT NOT NULL,
    executed_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

INSERT INTO notification_templates (id, course_id, event_type, title_template, body_template, enabled, updated_at)
VALUES (
    '00000000-0000-4000-8000-000000001010',
    NULL,
    'chat.message.reported',
    'Mensaje reportado en chat de {{courseTitle}}',
    'Se registro un reporte en el chat interno del curso {{courseTitle}}. Revisa la bandeja de moderacion.',
    TRUE,
    NOW()
);
