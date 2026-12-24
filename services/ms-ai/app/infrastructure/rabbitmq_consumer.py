import json
import logging
from datetime import datetime, timezone
from uuid import UUID

import aio_pika

from app.core.logging import correlation_id_ctx
from app.domain.services.audit_sampling_service import AuditSamplingService
from app.domain.services.evaluator_service import EvaluatorService
from app.infrastructure.database import AiRetentionTombstone, CourseAiProjection, ProcessedEvent
from app.infrastructure.llm_gateway import LlmGateway
from app.infrastructure.mongo_transcripts import MongoTranscriptRepository
from app.infrastructure.rabbitmq_publisher import RabbitMqEventPublisher
from app.infrastructure.redis_client import RedisParameterAndRateLimitClient

logger = logging.getLogger(__name__)

QUEUE_AI_EVENTS = "ai.events.queue"
QUEUE_AI_EVALUATION = "ai.evaluation.queue"
QUEUE_AI_EVALUATION_RETRY_5S = "ai.evaluation.retry.5s"
QUEUE_AI_EVALUATION_RETRY_30S = "ai.evaluation.retry.30s"
QUEUE_AI_EVALUATION_RETRY_120S = "ai.evaluation.retry.120s"
QUEUE_AI_DLQ = "ai.events.dlq"
QUEUE_AI_EVALUATION_DLQ = "ai.evaluation.dlq"

RETRY_QUEUES_SPEC = (
    (QUEUE_AI_EVALUATION_RETRY_5S, 5_000),
    (QUEUE_AI_EVALUATION_RETRY_30S, 30_000),
    (QUEUE_AI_EVALUATION_RETRY_120S, 120_000),
)


class RabbitMqEventConsumer:
    def __init__(
        self,
        *,
        rabbitmq_url: str,
        session_factory,
        redis_client: RedisParameterAndRateLimitClient,
        transcript_repo: MongoTranscriptRepository,
        llm_gateway: LlmGateway,
        event_publisher: RabbitMqEventPublisher | None,
    ) -> None:
        self._rabbitmq_url = rabbitmq_url
        self._session_factory = session_factory
        self._redis_client = redis_client
        self._transcript_repo = transcript_repo
        self._llm_gateway = llm_gateway
        self._event_publisher = event_publisher
        self._evaluator = EvaluatorService()
        self._audit_sampling = AuditSamplingService(self._evaluator)
        self._connection: aio_pika.abc.AbstractRobustConnection | None = None
        self._channel: aio_pika.abc.AbstractChannel | None = None
        self._consumer_tag: str | None = None

    async def start(self) -> None:
        try:
            self._connection = await aio_pika.connect_robust(self._rabbitmq_url)
            self._channel = await self._connection.channel()
            await self._channel.set_qos(prefetch_count=10)

            events_ex = await self._channel.declare_exchange(
                "codepath.events", aio_pika.ExchangeType.TOPIC, durable=True
            )
            retry_ex = await self._channel.declare_exchange(
                "codepath.retry", aio_pika.ExchangeType.TOPIC, durable=True
            )
            dlx_ex = await self._channel.declare_exchange(
                "codepath.dlx", aio_pika.ExchangeType.TOPIC, durable=True
            )

            dlq = await self._channel.declare_queue(QUEUE_AI_DLQ, durable=True)
            await dlq.bind(dlx_ex, routing_key=QUEUE_AI_DLQ)

            eval_dlq = await self._channel.declare_queue(QUEUE_AI_EVALUATION_DLQ, durable=True)
            await eval_dlq.bind(dlx_ex, routing_key=QUEUE_AI_EVALUATION_DLQ)

            for retry_queue_name, ttl_ms in RETRY_QUEUES_SPEC:
                retry_queue = await self._channel.declare_queue(
                    retry_queue_name,
                    durable=True,
                    arguments={
                        "x-message-ttl": ttl_ms,
                        "x-dead-letter-exchange": "codepath.events",
                        "x-dead-letter-routing-key": "ai.evaluation.retry",
                    },
                )
                await retry_queue.bind(retry_ex, routing_key=retry_queue_name)

            queue = await self._channel.declare_queue(
                QUEUE_AI_EVENTS,
                durable=True,
                arguments={
                    "x-dead-letter-exchange": "codepath.dlx",
                    "x-dead-letter-routing-key": QUEUE_AI_DLQ,
                },
            )
            for key in ("config.parameter.updated", "course.#", "ranking.p90_border.updated", "retention.anonymization.executed"):
                await queue.bind(events_ex, routing_key=key)

            eval_queue = await self._channel.declare_queue(
                QUEUE_AI_EVALUATION,
                durable=True,
                arguments={
                    "x-dead-letter-exchange": "codepath.dlx",
                    "x-dead-letter-routing-key": QUEUE_AI_EVALUATION_DLQ,
                },
            )
            for key in ("challenge.submitted", "ai.evaluation.retry"):
                await eval_queue.bind(events_ex, routing_key=key)

            self._consumer_tag = await queue.consume(self._on_message)
            await eval_queue.consume(self._on_message)
            logger.info(
                "RabbitMqEventConsumer iniciado en %s y %s",
                QUEUE_AI_EVENTS,
                QUEUE_AI_EVALUATION,
            )
        except Exception as exc:  # noqa: BLE001
            logger.warning("No se pudo iniciar RabbitMqEventConsumer: %s", exc)

    async def stop(self) -> None:
        if self._connection is not None:
            try:
                await self._connection.close()
            except Exception as exc:  # noqa: BLE001
                logger.warning("Error deteniendo RabbitMqEventConsumer: %s", exc)

    async def _on_message(self, message: aio_pika.abc.AbstractIncomingMessage) -> None:
        async with message.process(requeue=False):
            envelope = json.loads(message.body.decode("utf-8"))
            await self.handle_envelope(envelope)

    async def handle_envelope(self, envelope: dict) -> bool:
        raw_event_id = envelope.get("event_id")
        event_type = envelope.get("event_type")
        if not raw_event_id or not event_type:
            return False

        event_id = UUID(str(raw_event_id))
        cid = envelope.get("correlation_id") or ""
        token = correlation_id_ctx.set(cid)
        try:
            async with self._session_factory() as session:
                if await session.get(ProcessedEvent, event_id) is not None:
                    return False
                session.add(
                    ProcessedEvent(
                        event_id=event_id,
                        event_type=str(event_type),
                        processed_at=datetime.now(timezone.utc),
                    )
                )
                await session.commit()

                payload = envelope.get("payload") or {}
                if event_type == "config.parameter.updated":
                    code = payload.get("parameter_code")
                    new_val = payload.get("new_value")
                    if code and new_val is not None:
                        await self._redis_client.put_parameter_value(str(code), new_val)
                elif event_type in (
                    "course.created",
                    "course.activated",
                    "course.archived",
                    "course.schedule.updated",
                ):
                    await self._handle_course_projection(session, event_type, payload)
                elif event_type == "ranking.p90_border.updated":
                    raw_course_id = payload.get("course_id")
                    if raw_course_id:
                        await self._audit_sampling.upsert_p90_border_projection(
                            session,
                            course_id=UUID(str(raw_course_id)),
                            total_students=int(payload.get("total_students", 0)),
                            cut_size=int(payload.get("cut_size", 0)),
                            border_student_ids=list(payload.get("border_student_ids") or []),
                        )
                elif event_type == "challenge.submitted":
                    status = str(payload.get("status", "")).upper()
                    practice_mode = bool(payload.get("practice_mode", False))
                    if status == "PASSED" and not practice_mode:
                        await self._evaluator.evaluate_submission(
                            session,
                            submission_id=UUID(str(payload["submission_id"])),
                            course_id=UUID(str(payload["course_id"])),
                            challenge_id=UUID(str(payload["challenge_id"])),
                            student_user_id=UUID(str(payload["user_id"])),
                            redis_client=self._redis_client,
                            transcript_repo=self._transcript_repo,
                            llm_gateway=self._llm_gateway,
                            event_publisher=self._event_publisher,
                            correlation_id=cid or None,
                        )
                elif event_type == "ai.evaluation.retry":
                    await self._evaluator.evaluate_submission(
                        session,
                        submission_id=UUID(str(payload["submission_id"])),
                        course_id=UUID(str(payload["course_id"])),
                        challenge_id=UUID(str(payload["challenge_id"])),
                        student_user_id=UUID(str(payload["user_id"])),
                        redis_client=self._redis_client,
                        transcript_repo=self._transcript_repo,
                        llm_gateway=self._llm_gateway,
                        event_publisher=self._event_publisher,
                        correlation_id=cid or None,
                    )
                elif event_type == "retention.anonymization.executed":
                    raw_course_id = payload.get("course_id")
                    if raw_course_id:
                        course_id = UUID(str(raw_course_id))
                        if await session.get(AiRetentionTombstone, course_id) is None:
                            anon_tag = str(payload.get("anon_tag") or f"ANON-{str(course_id)[:8]}")
                            modified = await self._transcript_repo.anonymize_course_transcripts(course_id, anon_tag)
                            session.add(
                                AiRetentionTombstone(
                                    course_id=course_id,
                                    reason=str(payload.get("reason") or "PAR-16 retention decision"),
                                    anonymized_transcripts=modified,
                                    executed_at=datetime.now(timezone.utc),
                                )
                            )
                            await session.commit()
                return True
        finally:
            correlation_id_ctx.reset(token)

    @staticmethod
    async def _handle_course_projection(session, event_type: str, payload: dict) -> None:
        raw_course_id = payload.get("course_id")
        if not raw_course_id:
            return
        course_id = UUID(str(raw_course_id))
        now = datetime.now(timezone.utc)
        proj = await session.get(CourseAiProjection, course_id)
        if proj is None:
            proj = CourseAiProjection(course_id=course_id, updated_at=now)
            session.add(proj)

        if event_type == "course.created":
            prof = payload.get("professor_id")
            proj.professor_id = UUID(str(prof)) if prof else proj.professor_id
            proj.title = str(payload.get("title") or proj.title)
            proj.status = str(payload.get("status") or "DRAFT")
            if payload.get("planned_start_date"):
                proj.start_date = datetime.fromisoformat(
                    str(payload["planned_start_date"]).replace("Z", "+00:00")
                )
        elif event_type == "course.schedule.updated":
            if payload.get("planned_start_date"):
                proj.start_date = datetime.fromisoformat(
                    str(payload["planned_start_date"]).replace("Z", "+00:00")
                )
            else:
                proj.start_date = None
        elif event_type == "course.activated":
            proj.status = "ACTIVE"
        elif event_type == "course.archived":
            proj.status = "ARCHIVED"
        proj.updated_at = now
        await session.commit()
