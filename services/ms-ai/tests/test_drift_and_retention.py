from uuid import UUID, uuid4

import pytest

from app.infrastructure.database import AiEvaluation, AiRetentionTombstone
from app.infrastructure.rabbitmq_consumer import RabbitMqEventConsumer
from tests.conftest import ADMIN_USER_ID, STUDENT_A_ID, auth_headers


class _FakePublisher:
    def __init__(self) -> None:
        self.published: list[dict] = []

    async def publish(self, routing_key: str, payload: dict, correlation_id: str | None = None) -> None:
        self.published.append({"event_type": routing_key, "payload": payload, "correlation_id": correlation_id})


@pytest.mark.asyncio
async def test_drift_check_emits_alert_and_cohorts_and_retention_anonymizes(test_env):
    client = test_env["client"]
    course_id = UUID(test_env["course_id"])
    sf = test_env["session_factory"]
    publisher = _FakePublisher()
    test_env["app"].state.event_publisher = publisher

    # 1. Seed two evaluations with distinct model versions to trigger multiModelCohort
    async with sf() as session:
        for ver in ("2026.1", "2026.2"):
            session.add(
                AiEvaluation(
                    id=uuid4(),
                    submission_id=uuid4(),
                    course_id=course_id,
                    challenge_id=uuid4(),
                    student_user_id=UUID(STUDENT_A_ID),
                    status="EVALUATED",
                    final_score=80.0,
                    modifier_pct=0.0,
                    model_id="mock/codepath-evaluator-v1",
                    model_version=ver,
                    rubric_version="1.0",
                )
            )
        await session.commit()

    cohorts = await client.get(
        f"/api/v1/ai/courses/{course_id}/evaluator-cohorts",
        headers=auth_headers(ADMIN_USER_ID, "ADMIN"),
    )
    assert cohorts.status_code == 200
    assert cohorts.json()["multiModelCohort"] is True
    assert len(cohorts.json()["cohorts"]) == 2

    # 2. Drift check exceeding PAR-15 (5.0 / 10.0) flags driftDetected and emits ai.drift.detected
    drift = await client.post(
        "/api/v1/ai/admin/drift/check",
        headers=auth_headers(ADMIN_USER_ID, "ADMIN"),
        json={
            "triggerReason": "SCHEDULED_PAR15",
            "observedAvgDeviation": 6.4,
            "observedMaxDimDeviation": 11.2,
        },
    )
    assert drift.status_code == 200
    assert drift.json()["driftDetected"] is True
    assert "ai.drift.detected" in [e["event_type"] for e in publisher.published]

    # 3. Non-admin forbidden
    denied = await client.get(
        "/api/v1/ai/admin/drift/checks",
        headers=auth_headers(STUDENT_A_ID, "ALUMNO"),
    )
    assert denied.status_code == 403

    # 4. Retention anonymization event anonymizes transcripts and writes tombstone
    await test_env["transcript_repo"].append_interaction(
        session_id="sess-ret-1",
        course_id=course_id,
        challenge_id=uuid4(),
        student_user_id=UUID(STUDENT_A_ID),
        risk_level="LOW",
        challenge_subtype="CODING",
        user_message="Hola",
        assistant_message="Como lo pensas?",
        model_id="mock",
        provider="mock",
        model_version="1.0",
        fallback_used=False,
        leak_blocked=False,
        similarity_pct=0.0,
        jailbreak_flagged=False,
        latency_ms=10,
        correlation_id="corr-ret",
    )
    consumer = RabbitMqEventConsumer(
        rabbitmq_url="amqp://unused",
        session_factory=sf,
        redis_client=test_env["redis_client"],
        transcript_repo=test_env["transcript_repo"],
        llm_gateway=test_env["app"].state.llm_gateway,
        event_publisher=publisher,
    )
    handled = await consumer.handle_envelope(
        {
            "event_id": str(uuid4()),
            "event_type": "retention.anonymization.executed",
            "payload": {"course_id": str(course_id), "anon_tag": "ANON-F65", "reason": "PAR-16"},
        }
    )
    assert handled is True

    async with sf() as session:
        tomb = await session.get(AiRetentionTombstone, course_id)
        assert tomb is not None
        assert tomb.anonymized_transcripts >= 1
