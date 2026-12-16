CREATE TABLE notification_templates (
    id UUID PRIMARY KEY,
    course_id UUID,
    event_type VARCHAR(96) NOT NULL,
    title_template VARCHAR(255) NOT NULL,
    body_template TEXT NOT NULL,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    updated_by UUID,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE UNIQUE INDEX uq_notification_template_global
    ON notification_templates (event_type)
    WHERE course_id IS NULL;

CREATE UNIQUE INDEX uq_notification_template_course
    ON notification_templates (course_id, event_type)
    WHERE course_id IS NOT NULL;

CREATE TABLE in_app_notifications (
    id UUID PRIMARY KEY,
    recipient_user_id UUID NOT NULL,
    course_id UUID,
    event_type VARCHAR(96) NOT NULL,
    severity VARCHAR(16) NOT NULL DEFAULT 'INFO' CHECK (severity IN ('INFO', 'WARNING', 'ALERT')),
    title VARCHAR(255) NOT NULL,
    message TEXT NOT NULL,
    metadata_json JSONB NOT NULL DEFAULT '{}'::jsonb,
    is_read BOOLEAN NOT NULL DEFAULT FALSE,
    read_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    active BOOLEAN NOT NULL DEFAULT TRUE
);

CREATE INDEX idx_in_app_notifications_recipient
    ON in_app_notifications (recipient_user_id, active, is_read, created_at DESC);

CREATE TABLE email_delivery_logs (
    id UUID PRIMARY KEY,
    event_id UUID NOT NULL,
    event_type VARCHAR(96) NOT NULL,
    recipient_email VARCHAR(255) NOT NULL,
    subject VARCHAR(255) NOT NULL,
    status VARCHAR(16) NOT NULL CHECK (status IN ('SENT', 'FAILED')),
    error_message VARCHAR(500),
    sent_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    active BOOLEAN NOT NULL DEFAULT TRUE
);

CREATE INDEX idx_email_delivery_logs_event
    ON email_delivery_logs (event_id);

INSERT INTO notification_templates (id, course_id, event_type, title_template, body_template, enabled, updated_at)
VALUES
    ('00000000-0000-4000-8000-000000001001', NULL, 'challenge.published',
     'Nuevo desafio publicado: {{challengeTitle}}',
     'Se publico el desafio "{{challengeTitle}}" en {{courseTitle}}. {{customMessage}}',
     TRUE, NOW()),
    ('00000000-0000-4000-8000-000000001002', NULL, 'ranking.zone.changed',
     'Actualizacion de zona en el ranking',
     'Tu posicion en {{courseTitle}} cambio a {{newZone}}.',
     TRUE, NOW()),
    ('00000000-0000-4000-8000-000000001003', NULL, 'ai.jailbreak.detected',
     'Alerta de integridad IA',
     'Se detecto un posible intento de manipulacion en {{courseTitle}}.',
     TRUE, NOW()),
    ('00000000-0000-4000-8000-000000001004', NULL, 'ai.calibration.alert',
     'Alerta de calibracion del evaluador IA',
     'El evaluador IA de {{courseTitle}} requiere revision de calibracion.',
     TRUE, NOW()),
    ('00000000-0000-4000-8000-000000001005', NULL, 'course.grades.confirmed',
     'Notas finales confirmadas en {{courseTitle}}',
     'Ya estan confirmadas tus notas finales en {{courseTitle}} y se habilito la encuesta de cierre.',
     TRUE, NOW()),
    ('00000000-0000-4000-8000-000000001006', NULL, 'course.archived',
     'Curso {{courseTitle}} archivado',
     'El curso {{courseTitle}} paso a estado archivado en modo solo lectura.',
     TRUE, NOW()),
    ('00000000-0000-4000-8000-000000001007', NULL, 'course.enrollment.validated',
     'Inscripcion confirmada en {{courseTitle}}',
     'Tu inscripcion (legajo {{legajo}}) en {{courseTitle}} fue validada.',
     TRUE, NOW()),
    ('00000000-0000-4000-8000-000000001008', NULL, 'course.enrollment.pending',
     'Nueva solicitud de inscripcion pendiente',
     'El alumno legajo {{legajo}} solicito excepcion de inscripcion en {{courseTitle}}.',
     TRUE, NOW()),
    ('00000000-0000-4000-8000-000000001009', NULL, 'course.enrollment.exception_granted',
     'Excepcion de inscripcion aprobada',
     'Se aprobo tu inscripcion por excepcion en {{courseTitle}}.',
     TRUE, NOW());
