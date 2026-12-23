from datetime import datetime, timezone
from uuid import UUID, uuid4

import pytest

from app.domain.services.audit_sampling_service import AuditSamplingService
from app.domain.services.evaluator_service import EvaluatorService
from app.infrastructure.database import AiEvaluation
from app.infrastructure.rabbitmq_consumer import RabbitMqEventConsumer
from tests.conftest import PROF_USER_ID, STUDENT_A_ID, STUDENT_B_ID, auth_headers


class CapturingPublisher:
    def __init__(self) -> None:
        self.events: list[tuple[str, dict]] = []

    async def publish_audit_reviewed(self, **kwargs):
        self.events.append(("ai.audit.reviewed", kwargs))
        return kwargs

    async def publish_appeal_overridden(self, **kwargs):
        self.events.append(("ai.appeal.overridden", kwargs))
        return kwargs

    async def publish_evaluation_completed(self, **kwargs):
        self.events.append(("ai.evaluation.completed", kwargs))
        return kwargs


@pytest.mark.asyncio
async def test_audit_sampling_prioritizes_p90_border_and_enforces_par10(test_env):
    course_id = UUID(test_env["course_id"])
    challenge_id = UUID(test_env["challenge_id"])
    border_student_id = UUID(STUDENT_A_ID)
    other_student_id = UUID(STUDENT_B_ID)

    # 1. Consumer ingests ranking.p90_border.updated
    consumer = RabbitMqEventConsumer(
        rabbitmq_url="amqp://unused",
        session_factory=test_env["session_factory"],
        redis_client=test_env["redis_client"],
        transcript_repo=test_env["transcript_repo"],
        llm_gateway=test_env["app"].state.llm_gateway,
        event_publisher=None,
    )
    processed = await consumer.handle_envelope(
        {
            "event_id": str(uuid4()),
            "event_type": "ranking.p90_border.updated",
            "payload": {
                "course_id": str(course_id),
                "total_students": 15,
                "cut_size": 2,
                "border_student_ids": [str(border_student_id)],
            },
        }
    )
    assert processed is True

    # 2. Seed rubric and 10 evaluations for non-border student (target PAR-10 = 10% -> 1 sample)
    await test_env["redis_client"].put_parameter_value("PAR-10", 10)
    sampler = AuditSamplingService()
    async with test_env["session_factory"]() as session:
        await EvaluatorService().ensure_default_rubric(session)
        first_eval = AiEvaluation(
            id=uuid4(),
            submission_id=uuid4(),
            course_id=course_id,
            challenge_id=challenge_id,
            student_user_id=other_student_id,
            status="COMPLETED",
            final_score=78.0,
            modifier_pct=11.2,
            autonomy_score=80.0,
            clarity_score=75.0,
            progression_score=78.0,
            limits_score=85.0,
            efficiency_score=70.0,
            confidence=0.9,
            feedback_json={},
            model_id="mock/codepath-evaluator-v1",
            model_version="2026.1",
            rubric_version="v1.0.0",
            prompt_injection_detected=False,
            attempt_count=1,
            created_at=datetime.now(timezone.utc),
            updated_at=datetime.now(timezone.utc),
        )
        session.add(first_eval)
        await session.commit()
        s1 = await sampler.maybe_sample_evaluation(session, test_env["redis_client"], first_eval)
        assert s1 is not None
        assert s1.sampling_reason == "RANDOM_10PCT"

        # Next 8 evaluations from non-border student do NOT trigger extra sample (target still 1 for <=10 evals)
        for _ in range(8):
            ev = AiEvaluation(
                id=uuid4(),
                submission_id=uuid4(),
                course_id=course_id,
                challenge_id=challenge_id,
                student_user_id=other_student_id,
                status="COMPLETED",
                final_score=70.0,
                modifier_pct=8.0,
                autonomy_score=70.0,
                clarity_score=70.0,
                progression_score=70.0,
                limits_score=70.0,
                efficiency_score=70.0,
                confidence=0.8,
                feedback_json={},
                model_id="mock/codepath-evaluator-v1",
                model_version="2026.1",
                rubric_version="v1.0.0",
                prompt_injection_detected=False,
                attempt_count=1,
                created_at=datetime.now(timezone.utc),
                updated_at=datetime.now(timezone.utc),
            )
            session.add(ev)
            await session.commit()
            skipped = await sampler.maybe_sample_evaluation(session, test_env["redis_client"], ev)
            assert skipped is None

        # 10th evaluation from P90 border student IS prioritized into audit!
        border_eval = AiEvaluation(
            id=uuid4(),
            submission_id=uuid4(),
            course_id=course_id,
            challenge_id=challenge_id,
            student_user_id=border_student_id,
            status="COMPLETED",
            final_score=82.0,
            modifier_pct=12.8,
            autonomy_score=82.0,
            clarity_score=82.0,
            progression_score=82.0,
            limits_score=82.0,
            efficiency_score=82.0,
            confidence=0.92,
            feedback_json={},
            model_id="mock/codepath-evaluator-v1",
            model_version="2026.1",
            rubric_version="v1.0.0",
            prompt_injection_detected=False,
            attempt_count=1,
            created_at=datetime.now(timezone.utc),
            updated_at=datetime.now(timezone.utc),
        )
        session.add(border_eval)
        await session.commit()
        s_border = await sampler.maybe_sample_evaluation(session, test_env["redis_client"], border_eval)
        assert s_border is not None
        assert s_border.sampling_reason == "P90_BORDER"
        border_sample_id = str(s_border.id)
        random_sample_id = str(s1.id)

    # 3. Record transcript for border student
    await test_env["transcript_repo"].append_interaction(
        session_id=f"audit-sess-{uuid4()}",
        course_id=course_id,
        challenge_id=challenge_id,
        student_user_id=border_student_id,
        risk_level="LOW",
        challenge_subtype="CODE",
        user_message="Como valido el caso base?",
        assistant_message="Que ocurre cuando la entrada esta vacia?",
        model_id="mock/codepath-tutor-v1",
        provider="mock",
        model_version="2026.1",
        fallback_used=False,
        leak_blocked=False,
        similarity_pct=10.0,
        jailbreak_flagged=False,
        latency_ms=42,
        correlation_id="cid-audit",
    )

    # 4. Student is forbidden from audit inbox (403)
    client = test_env["client"]
    forbidden = await client.get(
        f"/api/v1/ai/courses/{course_id}/audit-samples",
        headers=auth_headers(STUDENT_A_ID, "ALUMNO"),
    )
    assert forbidden.status_code == 403

    # 5. Professor lists samples & coverage
    listed = await client.get(
        f"/api/v1/ai/courses/{course_id}/audit-samples",
        headers=auth_headers(PROF_USER_ID, "PROFESOR"),
    )
    assert listed.status_code == 200
    body = listed.json()
    assert body["coverage"]["completedCount"] == 10
    assert body["coverage"]["sampledCount"] == 2
    assert body["coverage"]["p90BorderCount"] == 1
    assert body["coverage"]["par10Percent"] == 10

    # 6. Transcript endpoint returns Mongo session
    tr = await client.get(
        f"/api/v1/ai/courses/{course_id}/audit-samples/{border_sample_id}/transcript",
        headers=auth_headers(PROF_USER_ID, "PROFESOR"),
    )
    assert tr.status_code == 200
    assert len(tr.json()["sessions"]) == 1

    # 7. CONFIRM emits ai.audit.reviewed only; OVERRIDE emits both ai.audit.reviewed + ai.appeal.overridden
    pub = CapturingPublisher()
    test_env["app"].state.event_publisher = pub

    confirm_resp = await client.post(
        f"/api/v1/ai/courses/{course_id}/audit-samples/{random_sample_id}/review",
        headers=auth_headers(PROF_USER_ID, "PROFESOR"),
        json={"decision": "CONFIRM", "note": "Puntaje alineado a la rubrica."},
    )
    assert confirm_resp.status_code == 200
    assert confirm_resp.json()["status"] == "CONFIRMED"
    assert [e[0] for e in pub.events] == ["ai.audit.reviewed"]

    pub.events.clear()
    override_resp = await client.post(
        f"/api/v1/ai/courses/{course_id}/audit-samples/{border_sample_id}/review",
        headers=auth_headers(PROF_USER_ID, "PROFESOR"),
        json={
            "decision": "OVERRIDE",
            "note": "El alumno demostro mayor autonomia en el borde P90.",
            "newScores": {
                "autonomy": 95,
                "clarity": 90,
                "progression": 90,
                "limits": 95,
                "efficiency": 90,
            },
        },
    )
    assert override_resp.status_code == 200
    ov = override_resp.json()
    assert ov["status"] == "OVERRIDDEN"
    assert ov["reviewedFinalScore"] > ov["originalFinalScore"]
    assert [e[0] for e in pub.events] == ["ai.audit.reviewed", "ai.appeal.overridden"]
