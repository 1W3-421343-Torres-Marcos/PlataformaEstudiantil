"""Add anonymized moderation audit log table without user_id or text.

Revision ID: 006_moderation_audit_logs
Revises: 005_appeals
Create Date: 2026-12-23
"""

from alembic import op
import sqlalchemy as sa
from sqlalchemy.dialects import postgresql

revision = "006_moderation_audit_logs"
down_revision = "005_appeals"
branch_labels = None
depends_on = None


def upgrade() -> None:
    op.create_table(
        "ai_moderation_events",
        sa.Column("id", sa.Uuid(), primary_key=True),
        sa.Column("context", sa.String(length=24), nullable=False),
        sa.Column("course_id", sa.Uuid(), nullable=True),
        sa.Column("decision", sa.String(length=16), nullable=False),
        sa.Column("severity", sa.String(length=16), nullable=False),
        sa.Column(
            "categories_json",
            postgresql.JSONB(astext_type=sa.Text()),
            nullable=False,
            server_default=sa.text("'[]'::jsonb"),
        ),
        sa.Column("model_id", sa.String(length=128), nullable=False),
        sa.Column("model_version", sa.String(length=64), nullable=False),
        sa.Column(
            "created_at",
            sa.DateTime(timezone=True),
            nullable=False,
            server_default=sa.text("NOW()"),
        ),
        sa.CheckConstraint(
            "context IN ('SURVEY_COMMENT', 'CHAT_SOCIAL', 'CHAT_ACADEMIC')",
            name="ck_ai_moderation_events_context",
        ),
        sa.CheckConstraint(
            "decision IN ('ALLOW', 'BLOCK')",
            name="ck_ai_moderation_events_decision",
        ),
        sa.CheckConstraint(
            "severity IN ('NONE', 'LOW', 'MEDIUM', 'HIGH')",
            name="ck_ai_moderation_events_severity",
        ),
        sa.CheckConstraint(
            "(context <> 'SURVEY_COMMENT') OR (course_id IS NULL)",
            name="ck_ai_moderation_events_survey_no_course",
        ),
    )
    op.create_index(
        "idx_ai_moderation_events_context_created",
        "ai_moderation_events",
        ["context", "created_at"],
    )


def downgrade() -> None:
    op.drop_index("idx_ai_moderation_events_context_created", table_name="ai_moderation_events")
    op.drop_table("ai_moderation_events")
