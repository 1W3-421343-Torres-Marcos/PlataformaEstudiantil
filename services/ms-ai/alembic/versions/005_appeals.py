"""Add AI appeals table for human review and audited overrides.

Revision ID: 005_appeals
Revises: 004_golden_set_calibration
Create Date: 2026-12-11
"""

from alembic import op
import sqlalchemy as sa
from sqlalchemy.dialects import postgresql

revision = "005_appeals"
down_revision = "004_golden_set_calibration"
branch_labels = None
depends_on = None


def upgrade() -> None:
    op.create_table(
        "ai_appeals",
        sa.Column("id", sa.Uuid(), primary_key=True),
        sa.Column("evaluation_id", sa.Uuid(), sa.ForeignKey("ai_evaluations.id"), nullable=False),
        sa.Column("submission_id", sa.Uuid(), nullable=False),
        sa.Column("course_id", sa.Uuid(), nullable=False),
        sa.Column("student_user_id", sa.Uuid(), nullable=False),
        sa.Column("reason", sa.Text(), nullable=False),
        sa.Column("status", sa.String(length=24), nullable=False, server_default="OPEN"),
        sa.Column("original_modifier_pct", sa.Float(), nullable=False),
        sa.Column("new_scores_json", postgresql.JSONB(astext_type=sa.Text()), nullable=True),
        sa.Column("new_final_score", sa.Float(), nullable=True),
        sa.Column("new_modifier_pct", sa.Float(), nullable=True),
        sa.Column("resolution_note", sa.Text(), nullable=True),
        sa.Column("resolved_by", sa.Uuid(), nullable=True),
        sa.Column("resolved_at", sa.DateTime(timezone=True), nullable=True),
        sa.Column(
            "created_at",
            sa.DateTime(timezone=True),
            nullable=False,
            server_default=sa.text("NOW()"),
        ),
        sa.CheckConstraint(
            "status IN ('OPEN', 'APPROVED_OVERRIDE', 'REJECTED')",
            name="ck_ai_appeals_status",
        ),
    )
    op.create_index(
        "idx_ai_appeals_course_status",
        "ai_appeals",
        ["course_id", "status", "created_at"],
    )
    op.create_index(
        "idx_ai_appeals_eval",
        "ai_appeals",
        ["evaluation_id"],
    )


def downgrade() -> None:
    op.drop_index("idx_ai_appeals_eval", table_name="ai_appeals")
    op.drop_index("idx_ai_appeals_course_status", table_name="ai_appeals")
    op.drop_table("ai_appeals")
