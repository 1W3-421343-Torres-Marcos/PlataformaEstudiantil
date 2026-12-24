"""Add drift monitoring checks and retention tombstones tables.

Revision ID: 010_drift_monitoring_and_cohorts
Revises: 009_llm_challenge_generations
Create Date: 2026-12-23
"""

from alembic import op
import sqlalchemy as sa
from sqlalchemy.dialects import postgresql

revision = "010_drift_monitoring_and_cohorts"
down_revision = "009_llm_challenge_generations"
branch_labels = None
depends_on = None


def upgrade() -> None:
    op.create_table(
        "ai_drift_checks",
        sa.Column("id", sa.Uuid(), primary_key=True),
        sa.Column("trigger_reason", sa.String(length=64), nullable=False),
        sa.Column("model_id", sa.String(length=128), nullable=False),
        sa.Column("model_version", sa.String(length=64), nullable=False),
        sa.Column("avg_deviation", sa.Float(), nullable=False),
        sa.Column("max_dim_deviation", sa.Float(), nullable=False),
        sa.Column("par15_avg_threshold", sa.Float(), nullable=False),
        sa.Column("par15_dim_threshold", sa.Float(), nullable=False),
        sa.Column("drift_detected", sa.Boolean(), nullable=False, server_default=sa.text("FALSE")),
        sa.Column(
            "details_json",
            postgresql.JSONB(astext_type=sa.Text()),
            nullable=False,
            server_default=sa.text("'{}'::jsonb"),
        ),
        sa.Column(
            "checked_at",
            sa.DateTime(timezone=True),
            nullable=False,
            server_default=sa.text("NOW()"),
        ),
    )
    op.create_index("idx_ai_drift_checks_checked_at", "ai_drift_checks", ["checked_at"])

    op.create_table(
        "ai_retention_tombstones",
        sa.Column("course_id", sa.Uuid(), primary_key=True),
        sa.Column("reason", sa.String(length=255), nullable=False),
        sa.Column("anonymized_transcripts", sa.Integer(), nullable=False, server_default="0"),
        sa.Column(
            "executed_at",
            sa.DateTime(timezone=True),
            nullable=False,
            server_default=sa.text("NOW()"),
        ),
    )


def downgrade() -> None:
    op.drop_table("ai_retention_tombstones")
    op.drop_index("idx_ai_drift_checks_checked_at", table_name="ai_drift_checks")
    op.drop_table("ai_drift_checks")
