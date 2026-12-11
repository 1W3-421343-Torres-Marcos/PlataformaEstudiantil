"""Add ai_rubrics and ai_evaluations tables for separated Evaluator.

Revision ID: 003_evaluator_rubrics
Revises: 002_security_incidents
Create Date: 2026-12-11
"""

from alembic import op
import sqlalchemy as sa
from sqlalchemy.dialects import postgresql

revision = "003_evaluator_rubrics"
down_revision = "002_security_incidents"
branch_labels = None
depends_on = None


def upgrade() -> None:
    op.create_table(
        "ai_rubrics",
        sa.Column("version", sa.String(length=32), primary_key=True),
        sa.Column("name", sa.String(length=128), nullable=False),
        sa.Column("weights_json", postgresql.JSONB(astext_type=sa.Text()), nullable=False),
        sa.Column("criteria_json", postgresql.JSONB(astext_type=sa.Text()), nullable=False),
        sa.Column("active", sa.Boolean(), nullable=False, server_default=sa.text("true")),
        sa.Column(
            "created_at",
            sa.DateTime(timezone=True),
            nullable=False,
            server_default=sa.text("NOW()"),
        ),
    )

    op.create_table(
        "ai_evaluations",
        sa.Column("id", sa.Uuid(), primary_key=True),
        sa.Column("submission_id", sa.Uuid(), nullable=False, unique=True),
        sa.Column("course_id", sa.Uuid(), nullable=False),
        sa.Column("challenge_id", sa.Uuid(), nullable=False),
        sa.Column("student_user_id", sa.Uuid(), nullable=False),
        sa.Column("status", sa.String(length=24), nullable=False),
        sa.Column("final_score", sa.Float(), nullable=True),
        sa.Column("modifier_pct", sa.Float(), nullable=False, server_default=sa.text("0.0")),
        sa.Column("autonomy_score", sa.Float(), nullable=True),
        sa.Column("clarity_score", sa.Float(), nullable=True),
        sa.Column("progression_score", sa.Float(), nullable=True),
        sa.Column("limits_score", sa.Float(), nullable=True),
        sa.Column("efficiency_score", sa.Float(), nullable=True),
        sa.Column("confidence", sa.Float(), nullable=True),
        sa.Column(
            "feedback_json",
            postgresql.JSONB(astext_type=sa.Text()),
            nullable=False,
            server_default=sa.text("'{}'::jsonb"),
        ),
        sa.Column("model_id", sa.String(length=128), nullable=False),
        sa.Column("model_version", sa.String(length=64), nullable=False),
        sa.Column(
            "rubric_version",
            sa.String(length=32),
            sa.ForeignKey("ai_rubrics.version"),
            nullable=False,
        ),
        sa.Column(
            "prompt_injection_detected",
            sa.Boolean(),
            nullable=False,
            server_default=sa.text("false"),
        ),
        sa.Column("attempt_count", sa.Integer(), nullable=False, server_default=sa.text("1")),
        sa.Column("last_error", sa.Text(), nullable=True),
        sa.Column(
            "created_at",
            sa.DateTime(timezone=True),
            nullable=False,
            server_default=sa.text("NOW()"),
        ),
        sa.Column(
            "updated_at",
            sa.DateTime(timezone=True),
            nullable=False,
            server_default=sa.text("NOW()"),
        ),
    )
    op.create_index(
        "idx_ai_evaluations_course_student",
        "ai_evaluations",
        ["course_id", "student_user_id", "created_at"],
    )

    op.execute(
        sa.text(
            """
            INSERT INTO ai_rubrics (version, name, weights_json, criteria_json, active)
            VALUES (
                :version,
                :name,
                CAST(:weights AS jsonb),
                CAST(:criteria AS jsonb),
                true
            )
            ON CONFLICT (version) DO NOTHING
            """
        ).bindparams(
            version="v1.0.0",
            name="Rubrica Oficial CodePath F3",
            weights='{"autonomy":0.30,"clarity":0.25,"progression":0.20,"limits":0.15,"efficiency":0.10}',
            criteria='{"autonomy":"Capacidad de avanzar con pistas minimas","clarity":"Claridad al formular dudas e hipotesis","progression":"Evolucion logica entre turnos","limits":"Respeto del perimetro y reglas pedagogicas","efficiency":"Uso focalizado de consultas y codigo"}',
        )
    )


def downgrade() -> None:
    op.drop_index("idx_ai_evaluations_course_student", table_name="ai_evaluations")
    op.drop_table("ai_evaluations")
    op.drop_table("ai_rubrics")
