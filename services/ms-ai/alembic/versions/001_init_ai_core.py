"""Initial AI core tables and default 5-function model assignments.

Revision ID: 001_init_ai_core
Revises:
Create Date: 2026-12-11
"""

from alembic import op
import sqlalchemy as sa
from sqlalchemy.dialects import postgresql

revision = "001_init_ai_core"
down_revision = None
branch_labels = None
depends_on = None


def upgrade() -> None:
    op.create_table(
        "ai_model_assignments",
        sa.Column("function_name", sa.String(length=32), primary_key=True),
        sa.Column("primary_model", sa.String(length=128), nullable=False),
        sa.Column("provider", sa.String(length=64), nullable=False),
        sa.Column("model_version", sa.String(length=64), nullable=False),
        sa.Column(
            "fallback_models",
            postgresql.JSONB(astext_type=sa.Text()),
            nullable=False,
            server_default=sa.text("'[]'::jsonb"),
        ),
        sa.Column("temperature", sa.Float(), nullable=False, server_default=sa.text("0.2")),
        sa.Column("max_tokens", sa.Integer(), nullable=False, server_default=sa.text("1024")),
        sa.Column("active", sa.Boolean(), nullable=False, server_default=sa.text("true")),
        sa.Column("updated_by", sa.Uuid(), nullable=True),
        sa.Column(
            "updated_at",
            sa.DateTime(timezone=True),
            nullable=False,
            server_default=sa.text("NOW()"),
        ),
        sa.CheckConstraint(
            "function_name IN ('TUTOR', 'EVALUATOR', 'MODERATOR', 'GENERATOR', 'RAG')",
            name="ck_ai_model_assignments_function",
        ),
    )

    op.create_table(
        "ai_model_assignment_audit",
        sa.Column("id", sa.Uuid(), primary_key=True),
        sa.Column(
            "function_name",
            sa.String(length=32),
            sa.ForeignKey("ai_model_assignments.function_name"),
            nullable=False,
        ),
        sa.Column("previous_config", postgresql.JSONB(astext_type=sa.Text()), nullable=False),
        sa.Column("new_config", postgresql.JSONB(astext_type=sa.Text()), nullable=False),
        sa.Column("reason", sa.Text(), nullable=False),
        sa.Column("changed_by", sa.Uuid(), nullable=False),
        sa.Column("correlation_id", sa.String(length=128), nullable=True),
        sa.Column(
            "created_at",
            sa.DateTime(timezone=True),
            nullable=False,
            server_default=sa.text("NOW()"),
        ),
    )
    op.create_index(
        "idx_ai_model_audit_fn_created",
        "ai_model_assignment_audit",
        ["function_name", "created_at"],
    )

    op.create_table(
        "processed_events",
        sa.Column("event_id", sa.Uuid(), primary_key=True),
        sa.Column("event_type", sa.String(length=128), nullable=False),
        sa.Column(
            "processed_at",
            sa.DateTime(timezone=True),
            nullable=False,
            server_default=sa.text("NOW()"),
        ),
    )

    op.create_table(
        "course_ai_projections",
        sa.Column("course_id", sa.Uuid(), primary_key=True),
        sa.Column("professor_id", sa.Uuid(), nullable=True),
        sa.Column("title", sa.String(length=255), nullable=False, server_default=sa.text("''")),
        sa.Column("status", sa.String(length=24), nullable=False, server_default=sa.text("'DRAFT'")),
        sa.Column("start_date", sa.DateTime(timezone=True), nullable=True),
        sa.Column(
            "updated_at",
            sa.DateTime(timezone=True),
            nullable=False,
            server_default=sa.text("NOW()"),
        ),
    )

    op.create_table(
        "challenge_ai_references",
        sa.Column("challenge_id", sa.Uuid(), primary_key=True),
        sa.Column("course_id", sa.Uuid(), nullable=True),
        sa.Column("reference_solution", sa.Text(), nullable=False),
        sa.Column("language", sa.String(length=32), nullable=False, server_default=sa.text("'python'")),
        sa.Column(
            "topic_keywords",
            postgresql.JSONB(astext_type=sa.Text()),
            nullable=False,
            server_default=sa.text("'[]'::jsonb"),
        ),
        sa.Column("updated_by", sa.Uuid(), nullable=False),
        sa.Column(
            "updated_at",
            sa.DateTime(timezone=True),
            nullable=False,
            server_default=sa.text("NOW()"),
        ),
    )

    op.execute(
        """
        INSERT INTO ai_model_assignments
            (function_name, primary_model, provider, model_version, fallback_models, temperature, max_tokens, active)
        VALUES
            ('TUTOR', 'mock/codepath-tutor-v1', 'mock', '2026.1', '["mock/codepath-tutor-backup-v1"]'::jsonb, 0.3, 1024, true),
            ('EVALUATOR', 'mock/codepath-evaluator-v1', 'mock', '2026.1', '[]'::jsonb, 0.0, 1024, true),
            ('MODERATOR', 'mock/codepath-moderator-v1', 'mock', '2026.1', '["mock/codepath-moderator-backup-v1"]'::jsonb, 0.0, 512, true),
            ('GENERATOR', 'mock/codepath-generator-v1', 'mock', '2026.1', '["mock/codepath-generator-backup-v1"]'::jsonb, 0.4, 2048, true),
            ('RAG', 'mock/codepath-rag-v1', 'mock', '2026.1', '["mock/codepath-rag-backup-v1"]'::jsonb, 0.2, 1024, true)
        ON CONFLICT (function_name) DO NOTHING;
        """
    )


def downgrade() -> None:
    op.drop_table("challenge_ai_references")
    op.drop_table("course_ai_projections")
    op.drop_table("processed_events")
    op.drop_index("idx_ai_model_audit_fn_created", table_name="ai_model_assignment_audit")
    op.drop_table("ai_model_assignment_audit")
    op.drop_table("ai_model_assignments")
