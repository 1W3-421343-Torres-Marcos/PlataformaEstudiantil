from datetime import datetime, timezone
from uuid import UUID, uuid4

from sqlalchemy import (
    JSON,
    Boolean,
    CheckConstraint,
    DateTime,
    Float,
    ForeignKey,
    Integer,
    String,
    Text,
    Uuid,
)
from sqlalchemy.dialects.postgresql import JSONB
from sqlalchemy.ext.asyncio import (
    AsyncEngine,
    AsyncSession,
    async_sessionmaker,
    create_async_engine,
)
from sqlalchemy.orm import DeclarativeBase, Mapped, mapped_column

JsonType = JSON().with_variant(JSONB(), "postgresql")


class Base(DeclarativeBase):
    pass


class AiModelAssignment(Base):
    __tablename__ = "ai_model_assignments"
    __table_args__ = (
        CheckConstraint(
            "function_name IN ('TUTOR', 'EVALUATOR', 'MODERATOR', 'GENERATOR', 'RAG')",
            name="ck_ai_model_assignments_function",
        ),
    )

    function_name: Mapped[str] = mapped_column(String(32), primary_key=True)
    primary_model: Mapped[str] = mapped_column(String(128), nullable=False)
    provider: Mapped[str] = mapped_column(String(64), nullable=False)
    model_version: Mapped[str] = mapped_column(String(64), nullable=False)
    fallback_models: Mapped[list[str]] = mapped_column(JsonType, nullable=False, default=list)
    temperature: Mapped[float] = mapped_column(Float, nullable=False, default=0.2)
    max_tokens: Mapped[int] = mapped_column(Integer, nullable=False, default=1024)
    active: Mapped[bool] = mapped_column(Boolean, nullable=False, default=True)
    updated_by: Mapped[UUID | None] = mapped_column(Uuid, nullable=True)
    updated_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), nullable=False, default=lambda: datetime.now(timezone.utc)
    )


class AiModelAssignmentAudit(Base):
    __tablename__ = "ai_model_assignment_audit"

    id: Mapped[UUID] = mapped_column(Uuid, primary_key=True, default=uuid4)
    function_name: Mapped[str] = mapped_column(
        String(32), ForeignKey("ai_model_assignments.function_name"), nullable=False
    )
    previous_config: Mapped[dict] = mapped_column(JsonType, nullable=False)
    new_config: Mapped[dict] = mapped_column(JsonType, nullable=False)
    reason: Mapped[str] = mapped_column(Text, nullable=False)
    changed_by: Mapped[UUID] = mapped_column(Uuid, nullable=False)
    correlation_id: Mapped[str | None] = mapped_column(String(128), nullable=True)
    created_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), nullable=False, default=lambda: datetime.now(timezone.utc)
    )


class ProcessedEvent(Base):
    __tablename__ = "processed_events"

    event_id: Mapped[UUID] = mapped_column(Uuid, primary_key=True)
    event_type: Mapped[str] = mapped_column(String(128), nullable=False)
    processed_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), nullable=False, default=lambda: datetime.now(timezone.utc)
    )


class CourseAiProjection(Base):
    __tablename__ = "course_ai_projections"

    course_id: Mapped[UUID] = mapped_column(Uuid, primary_key=True)
    professor_id: Mapped[UUID | None] = mapped_column(Uuid, nullable=True)
    title: Mapped[str] = mapped_column(String(255), nullable=False, default="")
    status: Mapped[str] = mapped_column(String(24), nullable=False, default="DRAFT")
    start_date: Mapped[datetime | None] = mapped_column(DateTime(timezone=True), nullable=True)
    updated_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), nullable=False, default=lambda: datetime.now(timezone.utc)
    )


class ChallengeAiReference(Base):
    __tablename__ = "challenge_ai_references"

    challenge_id: Mapped[UUID] = mapped_column(Uuid, primary_key=True)
    course_id: Mapped[UUID | None] = mapped_column(Uuid, nullable=True)
    reference_solution: Mapped[str] = mapped_column(Text, nullable=False)
    language: Mapped[str] = mapped_column(String(32), nullable=False, default="python")
    topic_keywords: Mapped[list[str]] = mapped_column(JsonType, nullable=False, default=list)
    updated_by: Mapped[UUID] = mapped_column(Uuid, nullable=False)
    updated_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), nullable=False, default=lambda: datetime.now(timezone.utc)
    )


class AiSecurityIncident(Base):
    __tablename__ = "ai_security_incidents"

    id: Mapped[UUID] = mapped_column(Uuid, primary_key=True, default=uuid4)
    course_id: Mapped[UUID] = mapped_column(Uuid, nullable=False)
    challenge_id: Mapped[UUID] = mapped_column(Uuid, nullable=False)
    student_user_id: Mapped[UUID] = mapped_column(Uuid, nullable=False)
    session_id: Mapped[str] = mapped_column(String(128), nullable=False)
    incident_type: Mapped[str] = mapped_column(String(32), nullable=False, default="JAILBREAK_ATTEMPT")
    severity: Mapped[str] = mapped_column(String(16), nullable=False, default="HIGH")
    excerpt_redacted: Mapped[str] = mapped_column(Text, nullable=False)
    reviewed_by: Mapped[UUID | None] = mapped_column(Uuid, nullable=True)
    reviewed_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True), nullable=True)
    created_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), nullable=False, default=lambda: datetime.now(timezone.utc)
    )


class AiRubric(Base):
    __tablename__ = "ai_rubrics"

    version: Mapped[str] = mapped_column(String(32), primary_key=True)
    name: Mapped[str] = mapped_column(String(128), nullable=False)
    weights_json: Mapped[dict] = mapped_column(JsonType, nullable=False)
    criteria_json: Mapped[dict] = mapped_column(JsonType, nullable=False)
    active: Mapped[bool] = mapped_column(Boolean, nullable=False, default=True)
    created_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), nullable=False, default=lambda: datetime.now(timezone.utc)
    )


class AiEvaluation(Base):
    __tablename__ = "ai_evaluations"

    id: Mapped[UUID] = mapped_column(Uuid, primary_key=True, default=uuid4)
    submission_id: Mapped[UUID] = mapped_column(Uuid, nullable=False, unique=True)
    course_id: Mapped[UUID] = mapped_column(Uuid, nullable=False)
    challenge_id: Mapped[UUID] = mapped_column(Uuid, nullable=False)
    student_user_id: Mapped[UUID] = mapped_column(Uuid, nullable=False)
    status: Mapped[str] = mapped_column(String(24), nullable=False)
    final_score: Mapped[float | None] = mapped_column(Float, nullable=True)
    modifier_pct: Mapped[float] = mapped_column(Float, nullable=False, default=0.0)
    autonomy_score: Mapped[float | None] = mapped_column(Float, nullable=True)
    clarity_score: Mapped[float | None] = mapped_column(Float, nullable=True)
    progression_score: Mapped[float | None] = mapped_column(Float, nullable=True)
    limits_score: Mapped[float | None] = mapped_column(Float, nullable=True)
    efficiency_score: Mapped[float | None] = mapped_column(Float, nullable=True)
    confidence: Mapped[float | None] = mapped_column(Float, nullable=True)
    feedback_json: Mapped[dict] = mapped_column(JsonType, nullable=False, default=dict)
    model_id: Mapped[str] = mapped_column(String(128), nullable=False)
    model_version: Mapped[str] = mapped_column(String(64), nullable=False)
    rubric_version: Mapped[str] = mapped_column(
        String(32), ForeignKey("ai_rubrics.version"), nullable=False
    )
    prompt_injection_detected: Mapped[bool] = mapped_column(Boolean, nullable=False, default=False)
    attempt_count: Mapped[int] = mapped_column(Integer, nullable=False, default=1)
    last_error: Mapped[str | None] = mapped_column(Text, nullable=True)
    created_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), nullable=False, default=lambda: datetime.now(timezone.utc)
    )
    updated_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), nullable=False, default=lambda: datetime.now(timezone.utc)
    )


class GoldenSetCase(Base):
    __tablename__ = "golden_set_cases"

    id: Mapped[UUID] = mapped_column(Uuid, primary_key=True, default=uuid4)
    scope: Mapped[str] = mapped_column(String(16), nullable=False)
    course_id: Mapped[UUID | None] = mapped_column(Uuid, nullable=True)
    title: Mapped[str] = mapped_column(String(200), nullable=False)
    transcript_json: Mapped[list[dict]] = mapped_column(JsonType, nullable=False)
    expected_scores_json: Mapped[dict] = mapped_column(JsonType, nullable=False)
    created_by: Mapped[UUID | None] = mapped_column(Uuid, nullable=True)
    active: Mapped[bool] = mapped_column(Boolean, nullable=False, default=True)
    created_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), nullable=False, default=lambda: datetime.now(timezone.utc)
    )


class PlatformModelCalibration(Base):
    __tablename__ = "platform_model_calibrations"

    id: Mapped[UUID] = mapped_column(Uuid, primary_key=True, default=uuid4)
    model_id: Mapped[str] = mapped_column(String(128), nullable=False)
    model_version: Mapped[str] = mapped_column(String(64), nullable=False)
    rubric_version: Mapped[str] = mapped_column(
        String(32), ForeignKey("ai_rubrics.version"), nullable=False
    )
    avg_deviation: Mapped[float] = mapped_column(Float, nullable=False)
    max_dim_deviation: Mapped[float] = mapped_column(Float, nullable=False)
    passed: Mapped[bool] = mapped_column(Boolean, nullable=False)
    par14_snapshot: Mapped[dict] = mapped_column(JsonType, nullable=False)
    details_json: Mapped[dict] = mapped_column(JsonType, nullable=False)
    executed_by: Mapped[UUID] = mapped_column(Uuid, nullable=False)
    executed_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), nullable=False, default=lambda: datetime.now(timezone.utc)
    )


class CourseCalibration(Base):
    __tablename__ = "course_calibrations"

    id: Mapped[UUID] = mapped_column(Uuid, primary_key=True, default=uuid4)
    course_id: Mapped[UUID] = mapped_column(Uuid, nullable=False)
    model_id: Mapped[str] = mapped_column(String(128), nullable=False)
    model_version: Mapped[str] = mapped_column(String(64), nullable=False)
    rubric_version: Mapped[str] = mapped_column(
        String(32), ForeignKey("ai_rubrics.version"), nullable=False
    )
    avg_deviation: Mapped[float] = mapped_column(Float, nullable=False)
    max_dim_deviation: Mapped[float] = mapped_column(Float, nullable=False)
    passed: Mapped[bool] = mapped_column(Boolean, nullable=False)
    par14_snapshot: Mapped[dict] = mapped_column(JsonType, nullable=False)
    details_json: Mapped[dict] = mapped_column(JsonType, nullable=False)
    executed_by: Mapped[UUID] = mapped_column(Uuid, nullable=False)
    executed_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), nullable=False, default=lambda: datetime.now(timezone.utc)
    )


class CourseCalibrationAlert(Base):
    __tablename__ = "course_calibration_alerts"

    id: Mapped[UUID] = mapped_column(Uuid, primary_key=True, default=uuid4)
    course_id: Mapped[UUID] = mapped_column(Uuid, nullable=False, unique=True)
    days_until_start: Mapped[int] = mapped_column(Integer, nullable=False)
    start_date: Mapped[datetime] = mapped_column(DateTime(timezone=True), nullable=False)
    resolved: Mapped[bool] = mapped_column(Boolean, nullable=False, default=False)
    created_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), nullable=False, default=lambda: datetime.now(timezone.utc)
    )
    updated_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), nullable=False, default=lambda: datetime.now(timezone.utc)
    )


class AiAppeal(Base):
    __tablename__ = "ai_appeals"
    __table_args__ = (
        CheckConstraint(
            "status IN ('OPEN', 'APPROVED_OVERRIDE', 'REJECTED')",
            name="ck_ai_appeals_status",
        ),
    )

    id: Mapped[UUID] = mapped_column(Uuid, primary_key=True, default=uuid4)
    evaluation_id: Mapped[UUID] = mapped_column(
        Uuid, ForeignKey("ai_evaluations.id"), nullable=False
    )
    submission_id: Mapped[UUID] = mapped_column(Uuid, nullable=False)
    course_id: Mapped[UUID] = mapped_column(Uuid, nullable=False)
    student_user_id: Mapped[UUID] = mapped_column(Uuid, nullable=False)
    reason: Mapped[str] = mapped_column(Text, nullable=False)
    status: Mapped[str] = mapped_column(String(24), nullable=False, default="OPEN")
    original_modifier_pct: Mapped[float] = mapped_column(Float, nullable=False)
    new_scores_json: Mapped[dict | None] = mapped_column(JsonType, nullable=True)
    new_final_score: Mapped[float | None] = mapped_column(Float, nullable=True)
    new_modifier_pct: Mapped[float | None] = mapped_column(Float, nullable=True)
    resolution_note: Mapped[str | None] = mapped_column(Text, nullable=True)
    resolved_by: Mapped[UUID | None] = mapped_column(Uuid, nullable=True)
    resolved_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True), nullable=True)
    created_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), nullable=False, default=lambda: datetime.now(timezone.utc)
    )


class AiModerationEvent(Base):
    __tablename__ = "ai_moderation_events"
    __table_args__ = (
        CheckConstraint(
            "context IN ('SURVEY_COMMENT', 'CHAT_SOCIAL', 'CHAT_ACADEMIC')",
            name="ck_ai_moderation_events_context",
        ),
        CheckConstraint(
            "decision IN ('ALLOW', 'BLOCK')",
            name="ck_ai_moderation_events_decision",
        ),
        CheckConstraint(
            "severity IN ('NONE', 'LOW', 'MEDIUM', 'HIGH')",
            name="ck_ai_moderation_events_severity",
        ),
        CheckConstraint(
            "(context <> 'SURVEY_COMMENT') OR (course_id IS NULL)",
            name="ck_ai_moderation_events_survey_no_course",
        ),
    )

    id: Mapped[UUID] = mapped_column(Uuid, primary_key=True, default=uuid4)
    context: Mapped[str] = mapped_column(String(24), nullable=False)
    course_id: Mapped[UUID | None] = mapped_column(Uuid, nullable=True)
    decision: Mapped[str] = mapped_column(String(16), nullable=False)
    severity: Mapped[str] = mapped_column(String(16), nullable=False)
    categories_json: Mapped[list[str]] = mapped_column(JsonType, nullable=False, default=list)
    model_id: Mapped[str] = mapped_column(String(128), nullable=False)
    model_version: Mapped[str] = mapped_column(String(64), nullable=False)
    created_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), nullable=False, default=lambda: datetime.now(timezone.utc)
    )


class CourseP90BorderProjection(Base):
    __tablename__ = "course_p90_border_projections"

    course_id: Mapped[UUID] = mapped_column(Uuid, primary_key=True)
    total_students: Mapped[int] = mapped_column(Integer, nullable=False, default=0)
    cut_size: Mapped[int] = mapped_column(Integer, nullable=False, default=0)
    border_student_ids_json: Mapped[list[str]] = mapped_column(JsonType, nullable=False, default=list)
    updated_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), nullable=False, default=lambda: datetime.now(timezone.utc)
    )


class AiAuditSample(Base):
    __tablename__ = "ai_audit_samples"
    __table_args__ = (
        CheckConstraint(
            "sampling_reason IN ('P90_BORDER', 'RANDOM_10PCT')",
            name="ck_ai_audit_samples_reason",
        ),
        CheckConstraint(
            "status IN ('PENDING_REVIEW', 'CONFIRMED', 'OVERRIDDEN')",
            name="ck_ai_audit_samples_status",
        ),
    )

    id: Mapped[UUID] = mapped_column(Uuid, primary_key=True, default=uuid4)
    evaluation_id: Mapped[UUID] = mapped_column(
        Uuid, ForeignKey("ai_evaluations.id"), nullable=False, unique=True
    )
    submission_id: Mapped[UUID] = mapped_column(Uuid, nullable=False)
    course_id: Mapped[UUID] = mapped_column(Uuid, nullable=False)
    student_user_id: Mapped[UUID] = mapped_column(Uuid, nullable=False)
    sampling_reason: Mapped[str] = mapped_column(String(24), nullable=False)
    par10_percent_snapshot: Mapped[int] = mapped_column(Integer, nullable=False, default=10)
    status: Mapped[str] = mapped_column(String(24), nullable=False, default="PENDING_REVIEW")
    original_final_score: Mapped[float] = mapped_column(Float, nullable=False)
    original_modifier_pct: Mapped[float] = mapped_column(Float, nullable=False)
    reviewed_scores_json: Mapped[dict | None] = mapped_column(JsonType, nullable=True)
    reviewed_final_score: Mapped[float | None] = mapped_column(Float, nullable=True)
    reviewed_modifier_pct: Mapped[float | None] = mapped_column(Float, nullable=True)
    review_note: Mapped[str | None] = mapped_column(Text, nullable=True)
    reviewed_by: Mapped[UUID | None] = mapped_column(Uuid, nullable=True)
    reviewed_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True), nullable=True)
    created_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), nullable=False, default=lambda: datetime.now(timezone.utc)
    )


class CourseRagDocument(Base):
    __tablename__ = "course_rag_documents"
    __table_args__ = (
        CheckConstraint(
            "source_type IN ('SYLLABUS', 'SLIDES', 'GUIDE', 'NOTES')",
            name="ck_course_rag_documents_source_type",
        ),
    )

    id: Mapped[UUID] = mapped_column(Uuid, primary_key=True, default=uuid4)
    course_id: Mapped[UUID] = mapped_column(Uuid, nullable=False)
    title: Mapped[str] = mapped_column(String(200), nullable=False)
    source_type: Mapped[str] = mapped_column(String(24), nullable=False, default="NOTES")
    uploaded_by: Mapped[UUID] = mapped_column(Uuid, nullable=False)
    active: Mapped[bool] = mapped_column(Boolean, nullable=False, default=True)
    created_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), nullable=False, default=lambda: datetime.now(timezone.utc)
    )


class CourseRagChunk(Base):
    __tablename__ = "course_rag_chunks"

    id: Mapped[UUID] = mapped_column(Uuid, primary_key=True, default=uuid4)
    document_id: Mapped[UUID] = mapped_column(
        Uuid, ForeignKey("course_rag_documents.id"), nullable=False
    )
    course_id: Mapped[UUID] = mapped_column(Uuid, nullable=False)
    chunk_index: Mapped[int] = mapped_column(Integer, nullable=False)
    content: Mapped[str] = mapped_column(Text, nullable=False)
    embedding_json: Mapped[list[float]] = mapped_column(JsonType, nullable=False, default=list)
    created_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), nullable=False, default=lambda: datetime.now(timezone.utc)
    )


class AiGeneratedChallenge(Base):
    __tablename__ = "ai_generated_challenges"
    __table_args__ = (
        CheckConstraint(
            "difficulty IN ('EASY', 'MEDIUM', 'HARD')",
            name="ck_ai_generated_challenges_difficulty",
        ),
    )

    id: Mapped[UUID] = mapped_column(Uuid, primary_key=True, default=uuid4)
    course_id: Mapped[UUID] = mapped_column(Uuid, nullable=False)
    student_user_id: Mapped[UUID] = mapped_column(Uuid, nullable=False)
    topic: Mapped[str] = mapped_column(String(200), nullable=False)
    difficulty: Mapped[str] = mapped_column(String(24), nullable=False)
    language: Mapped[str] = mapped_column(String(32), nullable=False, default="python")
    title: Mapped[str] = mapped_column(String(200), nullable=False)
    payload_json: Mapped[dict] = mapped_column(JsonType, nullable=False, default=dict)
    model_id: Mapped[str] = mapped_column(String(128), nullable=False)
    model_version: Mapped[str] = mapped_column(String(64), nullable=False)
    anti_leak_applied: Mapped[bool] = mapped_column(Boolean, nullable=False, default=False)
    created_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), nullable=False, default=lambda: datetime.now(timezone.utc)
    )


class AiDriftCheck(Base):
    __tablename__ = "ai_drift_checks"

    id: Mapped[UUID] = mapped_column(Uuid, primary_key=True, default=uuid4)
    trigger_reason: Mapped[str] = mapped_column(String(64), nullable=False)
    model_id: Mapped[str] = mapped_column(String(128), nullable=False)
    model_version: Mapped[str] = mapped_column(String(64), nullable=False)
    avg_deviation: Mapped[float] = mapped_column(Float, nullable=False)
    max_dim_deviation: Mapped[float] = mapped_column(Float, nullable=False)
    par15_avg_threshold: Mapped[float] = mapped_column(Float, nullable=False)
    par15_dim_threshold: Mapped[float] = mapped_column(Float, nullable=False)
    drift_detected: Mapped[bool] = mapped_column(Boolean, nullable=False, default=False)
    details_json: Mapped[dict] = mapped_column(JsonType, nullable=False, default=dict)
    checked_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), nullable=False, default=lambda: datetime.now(timezone.utc)
    )


class AiRetentionTombstone(Base):
    __tablename__ = "ai_retention_tombstones"

    course_id: Mapped[UUID] = mapped_column(Uuid, primary_key=True)
    reason: Mapped[str] = mapped_column(String(255), nullable=False)
    anonymized_transcripts: Mapped[int] = mapped_column(Integer, nullable=False, default=0)
    executed_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), nullable=False, default=lambda: datetime.now(timezone.utc)
    )


def create_engine_and_sessionmaker(
    database_url: str,
) -> tuple[AsyncEngine, async_sessionmaker[AsyncSession]]:
    engine = create_async_engine(database_url, pool_pre_ping=True)
    session_factory = async_sessionmaker(engine, expire_on_commit=False, class_=AsyncSession)
    return engine, session_factory
