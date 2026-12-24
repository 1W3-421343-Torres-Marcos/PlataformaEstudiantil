"""Add LLM challenge generation audit table.

Revision ID: 009_llm_challenge_generations
Revises: 008_rag_documents_chunks
Create Date: 2026-12-23
"""

from alembic import op
import sqlalchemy as sa
from sqlalchemy.dialects import postgresql

revision = "009_llm_challenge_generations"
down_revision = "008_rag_documents_chunks"
branch_labels = None
depends_on = None


def upgrade() -> None:
    op.create_table(
        "ai_generated_challenges",
        sa.Column("id", sa.Uuid(), primary_key=True),
        sa.Column("course_id", sa.Uuid(), nullable=False),
        sa.Column("student_user_id", sa.Uuid(), nullable=False),
        sa.Column("topic", sa.String(length=200), nullable=False),
        sa.Column("difficulty", sa.String(length=24), nullable=False),
        sa.Column("language", sa.String(length=32), nullable=False, server_default="python"),
        sa.Column("title", sa.String(length=200), nullable=False),
        sa.Column(
            "payload_json",
            postgresql.JSONB(astext_type=sa.Text()),
            nullable=False,
            server_default=sa.text("'{}'::jsonb"),
        ),
        sa.Column("model_id", sa.String(length=128), nullable=False),
        sa.Column("model_version", sa.String(length=64), nullable=False),
        sa.Column("anti_leak_applied", sa.Boolean(), nullable=False, server_default=sa.text("FALSE")),
        sa.Column(
            "created_at",
            sa.DateTime(timezone=True),
            nullable=False,
            server_default=sa.text("NOW()"),
        ),
        sa.CheckConstraint(
            "difficulty IN ('EASY', 'MEDIUM', 'HARD')",
            name="ck_ai_generated_challenges_difficulty",
        ),
    )
    op.create_index(
        "idx_ai_generated_challenges_course_student",
        "ai_generated_challenges",
        ["course_id", "student_user_id", "created_at"],
    )


def downgrade() -> None:
    op.drop_index("idx_ai_generated_challenges_course_student", table_name="ai_generated_challenges")
    op.drop_table("ai_generated_challenges")
