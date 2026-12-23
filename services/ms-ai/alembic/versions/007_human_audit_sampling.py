"""Add P90 border projections and human audit sampling table.

Revision ID: 007_human_audit_sampling
Revises: 006_moderation_audit_logs
Create Date: 2026-12-23
"""

from alembic import op
import sqlalchemy as sa
from sqlalchemy.dialects import postgresql

revision = "007_human_audit_sampling"
down_revision = "006_moderation_audit_logs"
branch_labels = None
depends_on = None


def upgrade() -> None:
    op.create_table(
        "course_p90_border_projections",
        sa.Column("course_id", sa.Uuid(), primary_key=True),
        sa.Column("total_students", sa.Integer(), nullable=False, server_default="0"),
        sa.Column("cut_size", sa.Integer(), nullable=False, server_default="0"),
        sa.Column(
            "border_student_ids_json",
            postgresql.JSONB(astext_type=sa.Text()),
            nullable=False,
            server_default=sa.text("'[]'::jsonb"),
        ),
        sa.Column(
            "updated_at",
            sa.DateTime(timezone=True),
            nullable=False,
            server_default=sa.text("NOW()"),
        ),
    )

    op.create_table(
        "ai_audit_samples",
        sa.Column("id", sa.Uuid(), primary_key=True),
        sa.Column(
            "evaluation_id",
            sa.Uuid(),
            sa.ForeignKey("ai_evaluations.id"),
            nullable=False,
            unique=True,
        ),
        sa.Column("submission_id", sa.Uuid(), nullable=False),
        sa.Column("course_id", sa.Uuid(), nullable=False),
        sa.Column("student_user_id", sa.Uuid(), nullable=False),
        sa.Column("sampling_reason", sa.String(length=24), nullable=False),
        sa.Column("par10_percent_snapshot", sa.Integer(), nullable=False, server_default="10"),
        sa.Column(
            "status",
            sa.String(length=24),
            nullable=False,
            server_default="PENDING_REVIEW",
        ),
        sa.Column("original_final_score", sa.Float(), nullable=False),
        sa.Column("original_modifier_pct", sa.Float(), nullable=False),
        sa.Column(
            "reviewed_scores_json",
            postgresql.JSONB(astext_type=sa.Text()),
            nullable=True,
        ),
        sa.Column("reviewed_final_score", sa.Float(), nullable=True),
        sa.Column("reviewed_modifier_pct", sa.Float(), nullable=True),
        sa.Column("review_note", sa.Text(), nullable=True),
        sa.Column("reviewed_by", sa.Uuid(), nullable=True),
        sa.Column("reviewed_at", sa.DateTime(timezone=True), nullable=True),
        sa.Column(
            "created_at",
            sa.DateTime(timezone=True),
            nullable=False,
            server_default=sa.text("NOW()"),
        ),
        sa.CheckConstraint(
            "sampling_reason IN ('P90_BORDER', 'RANDOM_10PCT')",
            name="ck_ai_audit_samples_reason",
        ),
        sa.CheckConstraint(
            "status IN ('PENDING_REVIEW', 'CONFIRMED', 'OVERRIDDEN')",
            name="ck_ai_audit_samples_status",
        ),
    )
    op.create_index(
        "idx_ai_audit_samples_course_status",
        "ai_audit_samples",
        ["course_id", "status", "created_at"],
    )


def downgrade() -> None:
    op.drop_index("idx_ai_audit_samples_course_status", table_name="ai_audit_samples")
    op.drop_table("ai_audit_samples")
    op.drop_table("course_p90_border_projections")
