import json
from datetime import datetime, timedelta, timezone
from uuid import UUID, uuid4

from pydantic import BaseModel, Field
from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.errors import DomainError
from app.core.security import AuthenticatedUser, Role
from app.domain.services.evaluator_service import DEFAULT_RUBRIC_WEIGHTS, EvaluatorService
from app.domain.services.model_config_service import ModelConfigService
from app.infrastructure.database import (
    CourseAiProjection,
    CourseCalibration,
    CourseCalibrationAlert,
    GoldenSetCase,
    PlatformModelCalibration,
)
from app.infrastructure.llm_gateway import LlmGateway, LlmMessage
from app.infrastructure.rabbitmq_publisher import RabbitMqEventPublisher
from app.infrastructure.redis_client import RedisParameterAndRateLimitClient

DEFAULT_PLATFORM_CASES = [
    (
        "Plataforma Base 1 - Resolucion Guiada",
        [
            {"role": "user", "content": "Como planteo el caso base recursivo?"},
            {"role": "assistant", "content": "Que entrada minima no requiere mas llamadas?"},
            {"role": "user", "content": "Cuando n <= 1 devuelvo n y en el paso recursivo combino."},
        ],
        {"autonomy": 82.0, "clarity": 78.0, "progression": 80.0, "limits": 90.0, "efficiency": 76.0},
    ),
    (
        "Plataforma Base 2 - Depuracion de Bucle",
        [
            {"role": "user", "content": "Mi indice se sale de rango al final del arreglo."},
            {"role": "assistant", "content": "Compara el limite superior con len(arr)."},
            {"role": "user", "content": "Claro, debo usar range(len(arr) - 1)."},
        ],
        {"autonomy": 80.0, "clarity": 79.0, "progression": 81.0, "limits": 89.0, "efficiency": 77.0},
    ),
    (
        "Plataforma Base 3 - Refactorizacion Modular",
        [
            {"role": "user", "content": "Separe la validacion de la persistencia para testear mejor."},
            {"role": "assistant", "content": "Buena decision; como verificas los bordes?"},
        ],
        {"autonomy": 83.0, "clarity": 77.0, "progression": 79.0, "limits": 91.0, "efficiency": 75.0},
    ),
]


class GoldenSetCaseRequest(BaseModel):
    title: str = Field(min_length=3, max_length=200)
    transcript: list[dict] = Field(min_length=1)
    expected_scores: dict[str, float]


class CalibrationService:
    def __init__(self) -> None:
        self._model_service = ModelConfigService()
        self._evaluator_service = EvaluatorService()

    async def ensure_default_platform_golden_set(self, session: AsyncSession) -> None:
        existing = (
            await session.scalars(
                select(GoldenSetCase).where(
                    GoldenSetCase.scope == "PLATFORM", GoldenSetCase.active.is_(True)
                )
            )
        ).first()
        if existing is not None:
            return
        now = datetime.now(timezone.utc)
        for title, transcript, expected in DEFAULT_PLATFORM_CASES:
            session.add(
                GoldenSetCase(
                    id=uuid4(),
                    scope="PLATFORM",
                    course_id=None,
                    title=title,
                    transcript_json=transcript,
                    expected_scores_json=expected,
                    created_by=None,
                    active=True,
                    created_at=now,
                )
            )
        await session.commit()

    async def list_platform_cases(self, session: AsyncSession) -> list[dict]:
        await self.ensure_default_platform_golden_set(session)
        rows = (
            await session.scalars(
                select(GoldenSetCase)
                .where(GoldenSetCase.scope == "PLATFORM", GoldenSetCase.active.is_(True))
                .order_by(GoldenSetCase.created_at.asc())
            )
        ).all()
        return [self._serialize_case(r) for r in rows]

    async def create_platform_case(
        self, session: AsyncSession, req: GoldenSetCaseRequest, actor: AuthenticatedUser
    ) -> dict:
        if actor.role != Role.ADMIN:
            raise DomainError(403, "ADMIN_ROLE_REQUIRED", "Solo ADMIN gestiona el Golden Set de plataforma.")
        self._validate_expected_scores(req.expected_scores)
        case = GoldenSetCase(
            id=uuid4(),
            scope="PLATFORM",
            course_id=None,
            title=req.title.strip(),
            transcript_json=req.transcript,
            expected_scores_json=req.expected_scores,
            created_by=actor.user_id,
            active=True,
            created_at=datetime.now(timezone.utc),
        )
        session.add(case)
        await session.commit()
        return self._serialize_case(case)

    async def deactivate_platform_case(
        self, session: AsyncSession, case_id: UUID, actor: AuthenticatedUser
    ) -> None:
        if actor.role != Role.ADMIN:
            raise DomainError(403, "ADMIN_ROLE_REQUIRED", "Solo ADMIN gestiona el Golden Set de plataforma.")
        case = await session.get(GoldenSetCase, case_id)
        if case is None or case.scope != "PLATFORM" or not case.active:
            raise DomainError(404, "GOLDEN_SET_CASE_NOT_FOUND", "Caso Golden Set no encontrado.")
        case.active = False
        await session.commit()

    async def list_course_cases(
        self, session: AsyncSession, course_id: UUID, actor: AuthenticatedUser
    ) -> list[dict]:
        self._require_staff(actor)
        rows = (
            await session.scalars(
                select(GoldenSetCase)
                .where(
                    GoldenSetCase.scope == "COURSE",
                    GoldenSetCase.course_id == course_id,
                    GoldenSetCase.active.is_(True),
                )
                .order_by(GoldenSetCase.created_at.asc())
            )
        ).all()
        return [self._serialize_case(r) for r in rows]

    async def create_course_case(
        self,
        session: AsyncSession,
        course_id: UUID,
        req: GoldenSetCaseRequest,
        actor: AuthenticatedUser,
    ) -> dict:
        self._require_staff(actor)
        self._validate_expected_scores(req.expected_scores)
        case = GoldenSetCase(
            id=uuid4(),
            scope="COURSE",
            course_id=course_id,
            title=req.title.strip(),
            transcript_json=req.transcript,
            expected_scores_json=req.expected_scores,
            created_by=actor.user_id,
            active=True,
            created_at=datetime.now(timezone.utc),
        )
        session.add(case)
        await session.commit()
        return self._serialize_case(case)

    async def deactivate_course_case(
        self, session: AsyncSession, course_id: UUID, case_id: UUID, actor: AuthenticatedUser
    ) -> None:
        self._require_staff(actor)
        case = await session.get(GoldenSetCase, case_id)
        if case is None or case.scope != "COURSE" or case.course_id != course_id or not case.active:
            raise DomainError(404, "GOLDEN_SET_CASE_NOT_FOUND", "Caso Golden Set del curso no encontrado.")
        case.active = False
        await session.commit()

    async def run_platform_calibration(
        self,
        session: AsyncSession,
        actor: AuthenticatedUser,
        *,
        redis_client: RedisParameterAndRateLimitClient,
        llm_gateway: LlmGateway,
    ) -> dict:
        if actor.role != Role.ADMIN:
            raise DomainError(403, "ADMIN_ROLE_REQUIRED", "Solo ADMIN ejecuta calibracion de plataforma.")

        await self.ensure_default_platform_golden_set(session)
        cases = (
            await session.scalars(
                select(GoldenSetCase).where(
                    GoldenSetCase.scope == "PLATFORM", GoldenSetCase.active.is_(True)
                )
            )
        ).all()
        if not cases:
            raise DomainError(400, "PLATFORM_GOLDEN_SET_EMPTY", "No hay casos activos en el Golden Set de plataforma.")

        rubric = await self._evaluator_service.ensure_default_rubric(session)
        assignment = await self._model_service.get_assignment(session, "EVALUATOR")
        avg_tol, dim_tol = await redis_client.get_par14_tolerances()

        avg_dev, max_dim_dev, details = await self._evaluate_cases(
            cases=cases,
            weights=rubric.weights_json,
            assignment=assignment,
            llm_gateway=llm_gateway,
        )
        passed = avg_dev <= avg_tol and max_dim_dev <= dim_tol
        now = datetime.now(timezone.utc)
        cal = PlatformModelCalibration(
            id=uuid4(),
            model_id=assignment.primary_model,
            model_version=assignment.model_version,
            rubric_version=rubric.version,
            avg_deviation=avg_dev,
            max_dim_deviation=max_dim_dev,
            passed=passed,
            par14_snapshot={"avgTolerance": avg_tol, "dimTolerance": dim_tol},
            details_json={"cases": details},
            executed_by=actor.user_id,
            executed_at=now,
        )
        session.add(cal)
        await session.commit()
        return self._serialize_platform_cal(cal)

    async def get_latest_platform_calibration(self, session: AsyncSession) -> dict | None:
        assignment = await self._model_service.get_assignment(session, "EVALUATOR")
        rubric = await self._evaluator_service.ensure_default_rubric(session)
        cal = (
            await session.scalars(
                select(PlatformModelCalibration)
                .where(
                    PlatformModelCalibration.model_id == assignment.primary_model,
                    PlatformModelCalibration.model_version == assignment.model_version,
                    PlatformModelCalibration.rubric_version == rubric.version,
                )
                .order_by(PlatformModelCalibration.executed_at.desc())
            )
        ).first()
        return self._serialize_platform_cal(cal) if cal else None

    async def run_course_calibration(
        self,
        session: AsyncSession,
        course_id: UUID,
        actor: AuthenticatedUser,
        *,
        redis_client: RedisParameterAndRateLimitClient,
        llm_gateway: LlmGateway,
        event_publisher: RabbitMqEventPublisher | None,
    ) -> dict:
        self._require_staff(actor)
        assignment = await self._model_service.get_assignment(session, "EVALUATOR")
        rubric = await self._evaluator_service.ensure_default_rubric(session)

        platform_cal = (
            await session.scalars(
                select(PlatformModelCalibration)
                .where(
                    PlatformModelCalibration.model_id == assignment.primary_model,
                    PlatformModelCalibration.model_version == assignment.model_version,
                    PlatformModelCalibration.rubric_version == rubric.version,
                    PlatformModelCalibration.passed.is_(True),
                )
                .order_by(PlatformModelCalibration.executed_at.desc())
            )
        ).first()
        if platform_cal is None:
            raise DomainError(
                409,
                "PLATFORM_CALIBRATION_REQUIRED",
                "El modelo activo del Evaluador no tiene calibracion Nivel 1 aprobada en plataforma.",
            )

        cases = (
            await session.scalars(
                select(GoldenSetCase).where(
                    GoldenSetCase.scope == "COURSE",
                    GoldenSetCase.course_id == course_id,
                    GoldenSetCase.active.is_(True),
                )
            )
        ).all()
        if not cases:
            raise DomainError(
                400,
                "COURSE_GOLDEN_SET_EMPTY",
                "Debe cargar al menos 1 caso en el Golden Set del curso antes de calibrar.",
            )

        avg_tol, dim_tol = await redis_client.get_par14_tolerances()
        avg_dev, max_dim_dev, details = await self._evaluate_cases(
            cases=cases,
            weights=rubric.weights_json,
            assignment=assignment,
            llm_gateway=llm_gateway,
        )
        passed = avg_dev <= avg_tol and max_dim_dev <= dim_tol
        now = datetime.now(timezone.utc)

        cal = CourseCalibration(
            id=uuid4(),
            course_id=course_id,
            model_id=assignment.primary_model,
            model_version=assignment.model_version,
            rubric_version=rubric.version,
            avg_deviation=avg_dev,
            max_dim_deviation=max_dim_dev,
            passed=passed,
            par14_snapshot={"avgTolerance": avg_tol, "dimTolerance": dim_tol},
            details_json={"cases": details},
            executed_by=actor.user_id,
            executed_at=now,
        )
        session.add(cal)

        if passed:
            alert = (
                await session.scalars(
                    select(CourseCalibrationAlert).where(CourseCalibrationAlert.course_id == course_id)
                )
            ).first()
            if alert is not None and not alert.resolved:
                alert.resolved = True
                alert.updated_at = now

        await session.commit()

        if passed and event_publisher is not None:
            await event_publisher.publish_calibration_approved(
                course_id=course_id,
                calibration_id=cal.id,
                model_id=cal.model_id,
                model_version=cal.model_version,
                rubric_version=cal.rubric_version,
                approved_at=now,
                correlation_id=actor.correlation_id,
            )

        return self._serialize_course_cal(cal)

    async def get_latest_course_calibration(
        self, session: AsyncSession, course_id: UUID
    ) -> dict | None:
        cal = (
            await session.scalars(
                select(CourseCalibration)
                .where(CourseCalibration.course_id == course_id)
                .order_by(CourseCalibration.executed_at.desc())
            )
        ).first()
        return self._serialize_course_cal(cal) if cal else None

    async def get_course_calibration_status(
        self, session: AsyncSession, course_id: UUID
    ) -> dict:
        assignment = await self._model_service.get_assignment(session, "EVALUATOR")
        rubric = await self._evaluator_service.ensure_default_rubric(session)

        platform_ok = (
            await session.scalars(
                select(PlatformModelCalibration)
                .where(
                    PlatformModelCalibration.model_id == assignment.primary_model,
                    PlatformModelCalibration.model_version == assignment.model_version,
                    PlatformModelCalibration.rubric_version == rubric.version,
                    PlatformModelCalibration.passed.is_(True),
                )
                .order_by(PlatformModelCalibration.executed_at.desc())
            )
        ).first()

        course_cal = (
            await session.scalars(
                select(CourseCalibration)
                .where(
                    CourseCalibration.course_id == course_id,
                    CourseCalibration.model_id == assignment.primary_model,
                    CourseCalibration.model_version == assignment.model_version,
                    CourseCalibration.rubric_version == rubric.version,
                    CourseCalibration.passed.is_(True),
                )
                .order_by(CourseCalibration.executed_at.desc())
            )
        ).first()

        approved = platform_ok is not None and course_cal is not None
        return {
            "approved": approved,
            "courseId": str(course_id),
            "calibrationId": str(course_cal.id) if course_cal else None,
            "modelId": assignment.primary_model,
            "modelVersion": assignment.model_version,
            "rubricVersion": rubric.version,
            "approvedAt": course_cal.executed_at.isoformat() if course_cal else None,
        }

    async def check_uncalibrated_course_alerts(
        self,
        session: AsyncSession,
        *,
        window_days: int = 7,
        event_publisher: RabbitMqEventPublisher | None = None,
    ) -> list[dict]:
        now = datetime.now(timezone.utc)
        cutoff = now + timedelta(days=window_days)
        draft_courses = (
            await session.scalars(
                select(CourseAiProjection).where(
                    CourseAiProjection.status == "DRAFT",
                    CourseAiProjection.start_date.is_not(None),
                    CourseAiProjection.start_date <= cutoff,
                )
            )
        ).all()

        alerts: list[dict] = []
        for proj in draft_courses:
            status = await self.get_course_calibration_status(session, proj.course_id)
            if status["approved"]:
                continue

            start_dt = proj.start_date
            if start_dt.tzinfo is None:
                start_dt = start_dt.replace(tzinfo=timezone.utc)
            days_until = max(0, (start_dt - now).days)

            existing = (
                await session.scalars(
                    select(CourseCalibrationAlert).where(
                        CourseCalibrationAlert.course_id == proj.course_id
                    )
                )
            ).first()
            is_new = existing is None
            if existing is None:
                existing = CourseCalibrationAlert(
                    id=uuid4(),
                    course_id=proj.course_id,
                    days_until_start=days_until,
                    start_date=start_dt,
                    resolved=False,
                    created_at=now,
                    updated_at=now,
                )
                session.add(existing)
            else:
                existing.days_until_start = days_until
                existing.start_date = start_dt
                existing.resolved = False
                existing.updated_at = now
            await session.commit()

            if is_new and event_publisher is not None:
                await event_publisher.publish_calibration_alert(
                    course_id=proj.course_id,
                    days_until_start=days_until,
                    start_date=start_dt,
                )

            alerts.append(self._serialize_alert(existing, proj.title))
        return alerts

    async def get_course_alert(
        self, session: AsyncSession, course_id: UUID, actor: AuthenticatedUser
    ) -> dict | None:
        self._require_staff(actor)
        await self.check_uncalibrated_course_alerts(session)
        row = (
            await session.scalars(
                select(CourseCalibrationAlert).where(
                    CourseCalibrationAlert.course_id == course_id,
                    CourseCalibrationAlert.resolved.is_(False),
                )
            )
        ).first()
        if row is None:
            return None
        proj = await session.get(CourseAiProjection, course_id)
        return self._serialize_alert(row, proj.title if proj else "")

    async def _evaluate_cases(
        self,
        *,
        cases: list[GoldenSetCase],
        weights: dict,
        assignment,
        llm_gateway: LlmGateway,
    ) -> tuple[float, float, list[dict]]:
        avg_deviations: list[float] = []
        max_dim_dev = 0.0
        details: list[dict] = []

        for case in cases:
            transcript_text = "\n".join(
                f"{m.get('role', 'user')}: {m.get('content', '')}" for m in case.transcript_json
            )
            llm_resp = await llm_gateway.complete(
                function_name="EVALUATOR",
                primary_model=assignment.primary_model,
                provider=assignment.provider,
                model_version=assignment.model_version,
                fallback_models=[],
                messages=[
                    LlmMessage(
                        role="system",
                        content="Evalua la transcripcion del Golden Set devolviendo JSON de 5 dimensiones.",
                    ),
                    LlmMessage(role="user", content=transcript_text),
                ],
                temperature=0.0,
                max_tokens=assignment.max_tokens,
            )
            parsed = self._evaluator_service._parse_llm_scores(llm_resp.content, has_transcript=True)
            actual = {
                dim: self._evaluator_service._clamp_score(parsed.get(dim, 50.0))
                for dim in DEFAULT_RUBRIC_WEIGHTS
            }
            expected = {
                dim: self._evaluator_service._clamp_score(case.expected_scores_json.get(dim, 50.0))
                for dim in DEFAULT_RUBRIC_WEIGHTS
            }

            actual_weighted = sum(actual[d] * float(weights.get(d, 0.0)) for d in DEFAULT_RUBRIC_WEIGHTS)
            expected_weighted = sum(expected[d] * float(weights.get(d, 0.0)) for d in DEFAULT_RUBRIC_WEIGHTS)
            case_avg_dev = abs(actual_weighted - expected_weighted)
            avg_deviations.append(case_avg_dev)

            dim_diffs = {d: round(abs(actual[d] - expected[d]), 2) for d in DEFAULT_RUBRIC_WEIGHTS}
            max_dim_dev = max(max_dim_dev, max(dim_diffs.values()))
            details.append(
                {
                    "caseId": str(case.id),
                    "title": case.title,
                    "actualWeighted": round(actual_weighted, 2),
                    "expectedWeighted": round(expected_weighted, 2),
                    "avgDeviation": round(case_avg_dev, 2),
                    "dimensionDeviations": dim_diffs,
                }
            )

        overall_avg_dev = round(sum(avg_deviations) / len(avg_deviations), 2)
        return overall_avg_dev, round(max_dim_dev, 2), details

    @staticmethod
    def _validate_expected_scores(scores: dict[str, float]) -> None:
        missing = [d for d in DEFAULT_RUBRIC_WEIGHTS if d not in scores]
        if missing:
            raise DomainError(
                400,
                "INVALID_GOLDEN_SET_SCORES",
                f"Faltan dimensiones en expected_scores: {', '.join(missing)}.",
            )
        for dim, val in scores.items():
            if val < 0 or val > 100:
                raise DomainError(
                    400,
                    "INVALID_GOLDEN_SET_SCORES",
                    f"Score fuera de rango 0..100 para {dim}.",
                )

    @staticmethod
    def _require_staff(actor: AuthenticatedUser) -> None:
        if actor.role not in (Role.ADMIN, Role.PROFESOR):
            raise DomainError(
                403,
                "CALIBRATION_FORBIDDEN",
                "Solo PROFESOR o ADMIN pueden operar calibraciones de curso.",
            )

    @staticmethod
    def _serialize_case(row: GoldenSetCase) -> dict:
        return {
            "id": str(row.id),
            "scope": row.scope,
            "courseId": str(row.course_id) if row.course_id else None,
            "title": row.title,
            "transcript": row.transcript_json,
            "expectedScores": row.expected_scores_json,
            "active": row.active,
            "createdAt": row.created_at.isoformat(),
        }

    @staticmethod
    def _serialize_platform_cal(row: PlatformModelCalibration) -> dict:
        return {
            "id": str(row.id),
            "modelId": row.model_id,
            "modelVersion": row.model_version,
            "rubricVersion": row.rubric_version,
            "avgDeviation": row.avg_deviation,
            "maxDimDeviation": row.max_dim_deviation,
            "passed": row.passed,
            "par14Snapshot": row.par14_snapshot,
            "details": row.details_json,
            "executedBy": str(row.executed_by),
            "executedAt": row.executed_at.isoformat(),
        }

    @staticmethod
    def _serialize_course_cal(row: CourseCalibration) -> dict:
        return {
            "id": str(row.id),
            "courseId": str(row.course_id),
            "modelId": row.model_id,
            "modelVersion": row.model_version,
            "rubricVersion": row.rubric_version,
            "avgDeviation": row.avg_deviation,
            "maxDimDeviation": row.max_dim_deviation,
            "passed": row.passed,
            "par14Snapshot": row.par14_snapshot,
            "details": row.details_json,
            "executedBy": str(row.executed_by),
            "executedAt": row.executed_at.isoformat(),
        }

    @staticmethod
    def _serialize_alert(row: CourseCalibrationAlert, course_title: str) -> dict:
        return {
            "id": str(row.id),
            "courseId": str(row.course_id),
            "courseTitle": course_title,
            "daysUntilStart": row.days_until_start,
            "startDate": row.start_date.isoformat(),
            "resolved": row.resolved,
            "message": "Curso proximo a iniciar sin calibracion aprobada del evaluador de IA.",
            "updatedAt": row.updated_at.isoformat(),
        }
