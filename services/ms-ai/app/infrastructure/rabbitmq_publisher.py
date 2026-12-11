import json
import logging
from datetime import datetime, timezone
from typing import Any
from uuid import UUID, uuid4

import aio_pika

from app.core.logging import correlation_id_ctx

logger = logging.getLogger(__name__)


class RabbitMqEventPublisher:
    """
    Publicador asincrono de eventos de dominio hacia codepath.events (RabbitMQ).
    """

    def __init__(self, rabbitmq_url: str, exchange_name: str = "codepath.events") -> None:
        self._rabbitmq_url = rabbitmq_url
        self._exchange_name = exchange_name
        self._connection: aio_pika.abc.AbstractRobustConnection | None = None
        self._channel: aio_pika.abc.AbstractChannel | None = None
        self._exchange: aio_pika.abc.AbstractExchange | None = None

    async def connect(self) -> None:
        try:
            self._connection = await aio_pika.connect_robust(self._rabbitmq_url)
            self._channel = await self._connection.channel()
            self._exchange = await self._channel.declare_exchange(
                self._exchange_name, aio_pika.ExchangeType.TOPIC, durable=True
            )
        except Exception as exc:  # noqa: BLE001
            logger.warning("No se pudo conectar RabbitMQ publisher al inicio: %s", exc)
            self._exchange = None

    async def close(self) -> None:
        if self._connection is not None:
            try:
                await self._connection.close()
            except Exception as exc:  # noqa: BLE001
                logger.warning("Error cerrando conexion RabbitMQ publisher: %s", exc)

    async def publish_event(
        self,
        routing_key: str,
        payload: dict[str, Any],
        correlation_id: str | None = None,
    ) -> dict[str, Any]:
        cid = correlation_id or correlation_id_ctx.get() or str(uuid4())
        envelope = {
            "event_id": str(uuid4()),
            "event_type": routing_key,
            "schema_version": "1.0",
            "occurred_at": datetime.now(timezone.utc).isoformat(),
            "correlation_id": cid,
            "producer": "ms-ai",
            "payload": payload,
        }

        if self._exchange is None:
            await self.connect()

        if self._exchange is None:
            logger.warning("Evento %s no publicado (RabbitMQ desconectado)", routing_key)
            return envelope

        try:
            msg = aio_pika.Message(
                body=json.dumps(envelope, ensure_ascii=False).encode("utf-8"),
                content_type="application/json",
                delivery_mode=aio_pika.DeliveryMode.PERSISTENT,
                message_id=envelope["event_id"],
                correlation_id=cid,
            )
            await self._exchange.publish(msg, routing_key=routing_key)
            logger.info("Evento IA publicado routingKey=%s eventId=%s", routing_key, envelope["event_id"])
        except Exception as exc:  # noqa: BLE001
            logger.warning("Error publicando evento %s en RabbitMQ: %s", routing_key, exc)

        return envelope

    async def publish_jailbreak_detected(
        self,
        *,
        incident_id: UUID,
        course_id: UUID,
        challenge_id: UUID,
        student_user_id: UUID,
        session_id: str,
        severity: str,
        detected_at: datetime,
        correlation_id: str | None = None,
    ) -> dict[str, Any]:
        return await self.publish_event(
            "ai.jailbreak.detected",
            {
                "incident_id": str(incident_id),
                "course_id": str(course_id),
                "challenge_id": str(challenge_id),
                "student_user_id": str(student_user_id),
                "session_id": session_id,
                "incident_type": "JAILBREAK_ATTEMPT",
                "severity": severity,
                "detected_at": detected_at.isoformat(),
            },
            correlation_id=correlation_id,
        )

    async def publish_evaluation_completed(
        self,
        *,
        submission_id: UUID,
        course_id: UUID,
        user_id: UUID,
        modifier_pct: float,
        model_id: str,
        model_version: str,
        rubric_version: str,
        correlation_id: str | None = None,
    ) -> dict[str, Any]:
        return await self.publish_event(
            "ai.evaluation.completed",
            {
                "submission_id": str(submission_id),
                "course_id": str(course_id),
                "user_id": str(user_id),
                "modifier_pct": modifier_pct,
                "model_id": model_id,
                "model_version": model_version,
                "rubric_version": rubric_version,
            },
            correlation_id=correlation_id,
        )

    async def publish_calibration_approved(
        self,
        *,
        course_id: UUID,
        calibration_id: UUID,
        model_id: str,
        model_version: str,
        rubric_version: str,
        approved_at: datetime,
        correlation_id: str | None = None,
    ) -> dict[str, Any]:
        return await self.publish_event(
            "ai.calibration.approved",
            {
                "course_id": str(course_id),
                "calibration_id": str(calibration_id),
                "model_id": model_id,
                "model_version": model_version,
                "rubric_version": rubric_version,
                "approved_at": approved_at.isoformat(),
            },
            correlation_id=correlation_id,
        )

    async def publish_calibration_alert(
        self,
        *,
        course_id: UUID,
        days_until_start: int,
        start_date: datetime,
        correlation_id: str | None = None,
    ) -> dict[str, Any]:
        return await self.publish_event(
            "ai.calibration.alert",
            {
                "course_id": str(course_id),
                "days_until_start": days_until_start,
                "start_date": start_date.isoformat(),
                "reason": "UNCALIBRATED_BEFORE_START",
            },
            correlation_id=correlation_id,
        )
