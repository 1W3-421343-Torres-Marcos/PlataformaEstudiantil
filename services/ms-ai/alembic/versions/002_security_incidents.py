"""Add ai_security_incidents table for silent anti-jailbreak alerts.

Revision ID: 002_security_incidents
Revises: 001_init_ai_core
Create Date: 2026-12-11
"""

from alembic import op
import sqlalchemy as sa

revision = "002_security_incidents"
down_revision = "001_init_ai_core"
branch_labels = None
depends_on = None


def upgrade() -> None:
    op.create_table(
        "ai_security_incidents",
        sa.Column("id", sa.Uuid(), primary_key=True),
        sa.Column("course_id", sa.Uuid(), nullable=False),
        sa.Column("challenge_id", sa.Uuid(), nullable=False),
        sa.Column("student_user_id", sa.Uuid(), nullable=False),
        sa.Column("session_id", sa.String(length=128), nullable=False),
        sa.Column("incident_type", sa.String(length=32), nullable=False),
        sa.Column("severity", sa.String(length=16), nullable=False),
        sa.Column("excerpt_redacted", sa.Text(), nullable=False),
        sa.Column("reviewed_by", sa.Uuid(), nullable=True),
        sa.Column("reviewed_at", sa.DateTime(timezone=True), nullable=True),
        sa.Column(
            "created_at",
            sa.DateTime(timezone=True),
            nullable=False,
            server_default=sa.text("NOW()"),
        ),
    )
    op.create_index(
        "idx_ai_incidents_course_created",
        "ai_security_incidents",
        ["course_id", "created_at"],
    )


def downgrade() -> None:
    op.drop_index("idx_ai_incidents_course_created", table_name="ai_security_incidents")
    op.drop_table("ai_security_incidents")
