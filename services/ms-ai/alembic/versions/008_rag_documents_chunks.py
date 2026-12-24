"""Add RAG documents and chunks tables with pgvector embedding column.

Revision ID: 008_rag_documents_chunks
Revises: 007_human_audit_sampling
Create Date: 2026-12-23
"""

from alembic import op
import sqlalchemy as sa
from sqlalchemy.dialects import postgresql

revision = "008_rag_documents_chunks"
down_revision = "007_human_audit_sampling"
branch_labels = None
depends_on = None


def upgrade() -> None:
    op.create_table(
        "course_rag_documents",
        sa.Column("id", sa.Uuid(), primary_key=True),
        sa.Column("course_id", sa.Uuid(), nullable=False),
        sa.Column("title", sa.String(length=200), nullable=False),
        sa.Column("source_type", sa.String(length=24), nullable=False, server_default="NOTES"),
        sa.Column("uploaded_by", sa.Uuid(), nullable=False),
        sa.Column("active", sa.Boolean(), nullable=False, server_default=sa.text("TRUE")),
        sa.Column(
            "created_at",
            sa.DateTime(timezone=True),
            nullable=False,
            server_default=sa.text("NOW()"),
        ),
        sa.CheckConstraint(
            "source_type IN ('SYLLABUS', 'SLIDES', 'GUIDE', 'NOTES')",
            name="ck_course_rag_documents_source_type",
        ),
    )
    op.create_index("idx_course_rag_documents_course", "course_rag_documents", ["course_id", "active"])

    op.create_table(
        "course_rag_chunks",
        sa.Column("id", sa.Uuid(), primary_key=True),
        sa.Column("document_id", sa.Uuid(), sa.ForeignKey("course_rag_documents.id"), nullable=False),
        sa.Column("course_id", sa.Uuid(), nullable=False),
        sa.Column("chunk_index", sa.Integer(), nullable=False),
        sa.Column("content", sa.Text(), nullable=False),
        sa.Column(
            "embedding_json",
            postgresql.JSONB(astext_type=sa.Text()),
            nullable=False,
            server_default=sa.text("'[]'::jsonb"),
        ),
        sa.Column(
            "created_at",
            sa.DateTime(timezone=True),
            nullable=False,
            server_default=sa.text("NOW()"),
        ),
    )
    op.create_index("idx_course_rag_chunks_course", "course_rag_chunks", ["course_id", "document_id"])

    # Add native pgvector column when running on PostgreSQL with pgvector installed.
    bind = op.get_bind()
    if bind.dialect.name == "postgresql":
        op.execute("CREATE EXTENSION IF NOT EXISTS vector")
        op.execute("ALTER TABLE course_rag_chunks ADD COLUMN IF NOT EXISTS embedding vector(64)")


def downgrade() -> None:
    op.drop_index("idx_course_rag_chunks_course", table_name="course_rag_chunks")
    op.drop_table("course_rag_chunks")
    op.drop_index("idx_course_rag_documents_course", table_name="course_rag_documents")
    op.drop_table("course_rag_documents")
