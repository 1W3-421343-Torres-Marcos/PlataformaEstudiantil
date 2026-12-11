"""Add Golden Set 2-level calibration and pre-start alert tables.

Revision ID: 004_golden_set_calibration
Revises: 003_evaluator_rubrics
Create Date: 2026-12-11
"""

import json
from uuid import uuid4

from alembic import op
import sqlalchemy as sa
from sqlalchemy.dialects import postgresql

revision = "004_golden_set_calibration"
down_revision = "003_evaluator_rubrics"
branch_labels = None
depends_on = None


def upgrade() -> None:
    op.create_table(
        "golden_set_cases",
        sa.Column("id", sa.Uuid(), primary_key=True),
        sa.Column("scope", sa.String(length=16), nullable=False),
        sa.Column("course_id", sa.Uuid(), nullable=True),
        sa.Column("title", sa.String(length=200), nullable=False),
        sa.Column("transcript_json", postgresql.JSONB(astext_type=sa.Text()), nullable=False),
        sa.Column("expected_scores_json", postgresql.JSONB(astext_type=sa.Text()), nullable=False),
        sa.Column("created_by", sa.Uuid(), nullable=True),
        sa.Column("active", sa.Boolean(), nullable=False, server_default=sa.text("true")),
        sa.Column(
            "created_at",
            sa.DateTime(timezone=True),
            nullable=False,
            server_default=sa.text("NOW()"),
        ),
        sa.CheckConstraint("scope IN ('PLATFORM', 'COURSE')", name="ck_golden_set_scope"),
    )
    op.create_index(
        "idx_golden_set_scope_course",
        "golden_set_cases",
        ["scope", "course_id", "active"],
    )

    op.create_table(
        "platform_model_calibrations",
        sa.Column("id", sa.Uuid(), primary_key=True),
        sa.Column("model_id", sa.String(length=128), nullable=False),
        sa.Column("model_version", sa.String(length=64), nullable=False),
        sa.Column(
            "rubric_version",
            sa.String(length=32),
            sa.ForeignKey("ai_rubrics.version"),
            nullable=False,
        ),
        sa.Column("avg_deviation", sa.Float(), nullable=False),
        sa.Column("max_dim_deviation", sa.Float(), nullable=False),
        sa.Column("passed", sa.Boolean(), nullable=False),
        sa.Column("par14_snapshot", postgresql.JSONB(astext_type=sa.Text()), nullable=False),
        sa.Column("details_json", postgresql.JSONB(astext_type=sa.Text()), nullable=False),
        sa.Column("executed_by", sa.Uuid(), nullable=False),
        sa.Column(
            "executed_at",
            sa.DateTime(timezone=True),
            nullable=False,
            server_default=sa.text("NOW()"),
        ),
    )

    op.create_table(
        "course_calibrations",
        sa.Column("id", sa.Uuid(), primary_key=True),
        sa.Column("course_id", sa.Uuid(), nullable=False),
        sa.Column("model_id", sa.String(length=128), nullable=False),
        sa.Column("model_version", sa.String(length=64), nullable=False),
        sa.Column(
            "rubric_version",
            sa.String(length=32),
            sa.ForeignKey("ai_rubrics.version"),
            nullable=False,
        ),
        sa.Column("avg_deviation", sa.Float(), nullable=False),
        sa.Column("max_dim_deviation", sa.Float(), nullable=False),
        sa.Column("passed", sa.Boolean(), nullable=False),
        sa.Column("par14_snapshot", postgresql.JSONB(astext_type=sa.Text()), nullable=False),
        sa.Column("details_json", postgresql.JSONB(astext_type=sa.Text()), nullable=False),
        sa.Column("executed_by", sa.Uuid(), nullable=False),
        sa.Column(
            "executed_at",
            sa.DateTime(timezone=True),
            nullable=False,
            server_default=sa.text("NOW()"),
        ),
    )
    op.create_index(
        "idx_course_calibrations_course_exec",
        "course_calibrations",
        ["course_id", "executed_at"],
    )

    op.create_table(
        "course_calibration_alerts",
        sa.Column("id", sa.Uuid(), primary_key=True),
        sa.Column("course_id", sa.Uuid(), nullable=False, unique=True),
        sa.Column("days_until_start", sa.Integer(), nullable=False),
        sa.Column("start_date", sa.DateTime(timezone=True), nullable=False),
        sa.Column("resolved", sa.Boolean(), nullable=False, server_default=sa.text("false")),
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

    platform_seeds = [
        (
            str(uuid4()),
            "Plataforma Base 1 - Resolucion Guiada",
            json.dumps(
                [
                    {"role": "user", "content": "Como planteo el caso base recursivo?"},
                    {"role": "assistant", "content": "Que entrada minima no requiere mas llamadas?"},
                    {"role": "user", "content": "Cuando n <= 1 devuelvo n y en el paso recursivo combino."},
                ]
            ),
            json.dumps({"autonomy": 82, "clarity": 78, "progression": 80, "limits": 90, "efficiency": 76}),
        ),
        (
            str(uuid4()),
            "Plataforma Base 2 - Depuracion de Bucle",
            json.dumps(
                [
                    {"role": "user", "content": "Mi indice se sale de rango al final del arreglo."},
                    {"role": "assistant", "content": "Compara el limite superior con len(arr)."},
                    {"role": "user", "content": "Claro, debo usar range(len(arr) - 1)."},
                ]
            ),
            json.dumps({"autonomy": 80, "clarity": 79, "progression": 81, "limits": 89, "efficiency": 77}),
        ),
        (
            str(uuid4()),
            "Plataforma Base 3 - Refactorizacion Modular",
            json.dumps(
                [
                    {"role": "user", "content": "Separe la validacion de la persistencia para testear mejor."},
                    {"role": "assistant", "content": "Buena decision; como verificas los bordes?"},
                ]
            ),
            json.dumps({"autonomy": 83, "clarity": 77, "progression": 79, "limits": 91, "efficiency": 75}),
        ),
    ]

    for case_id, title, transcript, expected in platform_seeds:
        op.execute(
            sa.text(
                """
                INSERT INTO golden_set_cases
                    (id, scope, course_id, title, transcript_json, expected_scores_json, active)
                VALUES
                    (CAST(:id AS uuid), 'PLATFORM', NULL, :title, CAST(:transcript AS jsonb), CAST(:expected AS jsonb), true)
                """
            ).bindparams(
                id=case_id,
                title=title,
                transcript=transcript,
                expected=expected,
            )
        )


def downgrade() -> None:
    op.drop_table("course_calibration_alerts")
    op.drop_index("idx_course_calibrations_course_exec", table_name="course_calibrations")
    op.drop_table("course_calibrations")
    op.drop_table("platform_model_calibrations")
    op.drop_index("idx_golden_set_scope_course", table_name="golden_set_cases")
    op.drop_table("golden_set_cases")
