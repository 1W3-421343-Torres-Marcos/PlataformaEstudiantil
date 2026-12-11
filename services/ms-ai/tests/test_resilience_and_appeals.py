import json
from uuid import uuid4

from app.infrastructure.llm_gateway import LlmGateway
from app.infrastructure.rabbitmq_consumer import RabbitMqEventConsumer
from tests.conftest import (
    ADMIN_USER_ID,
    PROF_USER_ID as PROFESSOR_USER_ID,
    STUDENT_A_ID as STUDENT_USER_ID,
    TEST_GATEWAY_SECRET,
    auth_headers,
)


class RecordingEventPublisher:
    def __init__(self) -> None:
        self.completed: list[dict] = []
        self.retries: list[dict] = []
        self.dlqs: list[dict] = []
        self.appeals_overridden: list[dict] = []

    async def publish_evaluation_completed(self, **kwargs) -> dict:
        self.completed.append(kwargs)
        return kwargs

    async def publish_evaluation_retry(self, **kwargs) -> dict:
        self.retries.append(kwargs)
        return kwargs

    async def publish_evaluation_dlq(self, **kwargs) -> dict:
        self.dlqs.append(kwargs)
        return kwargs

    async def publish_appeal_overridden(self, **kwargs) -> dict:
        self.appeals_overridden.append(kwargs)
        return kwargs


async def test_tutor_unavailable_returns_neutral_message_and_forces_neutral_evaluation(test_env):
    client = test_env["client"]
    app = test_env["app"]
    course_id = test_env["course_id"]
    challenge_id = test_env["challenge_id"]
    publisher = RecordingEventPublisher()
    app.state.event_publisher = publisher

    async def failing_completion(**kwargs):
        raise RuntimeError("Upstream LLM timeout")

    app.state.llm_gateway = LlmGateway(test_env["settings"], completion_fn=failing_completion)

    tutor_resp = await client.post(
        "/api/v1/ai/tutor/chat",
        headers=auth_headers(STUDENT_USER_ID, "ALUMNO"),
        json={
            "course_id": course_id,
            "challenge_id": challenge_id,
            "challenge_title": "Busqueda binaria",
            "student_message": "Como elijo el pivote del medio sin desbordar?",
        },
    )
    assert tutor_resp.status_code == 200
    body = tutor_resp.json()
    assert body["tutorAvailable"] is False
    assert "neutro" in body["reply"].lower()

    submission_id = str(uuid4())
    eval_resp = await client.post(
        "/api/v1/ai/evaluations/evaluate",
        headers=auth_headers(PROFESSOR_USER_ID, "PROFESOR"),
        json={
            "submission_id": submission_id,
            "course_id": course_id,
            "challenge_id": challenge_id,
            "student_user_id": STUDENT_USER_ID,
            "session_id": body["sessionId"],
        },
    )
    assert eval_resp.status_code == 200
    eval_data = eval_resp.json()
    assert eval_data["status"] == "NEUTRAL_TUTOR_DOWN"
    assert eval_data["finalScore"] == 50.0
    assert eval_data["modifierPct"] == 0.0
    assert len(publisher.completed) == 1
    assert publisher.completed[0]["modifier_pct"] == 0.0


async def test_evaluator_deferred_retries_5s_30s_120s_to_dlq_blocks_archive_and_recovers_on_retry(test_env):
    client = test_env["client"]
    app = test_env["app"]
    course_id = test_env["course_id"]
    challenge_id = test_env["challenge_id"]
    submission_id = str(uuid4())

    publisher = RecordingEventPublisher()
    app.state.event_publisher = publisher

    llm_should_fail = True

    class FakeChoiceMsg:
        def __init__(self, content: str) -> None:
            self.content = content

    class FakeChoice:
        def __init__(self, content: str) -> None:
            self.message = FakeChoiceMsg(content)

    class FakeCompletionResponse:
        def __init__(self, content: str) -> None:
            self.choices = [FakeChoice(content)]

    async def toggleable_completion(**kwargs):
        if llm_should_fail:
            raise RuntimeError("Rate limit 429 from provider")
        return FakeCompletionResponse(
            json.dumps(
                {
                    "autonomy": 85,
                    "clarity": 80,
                    "progression": 80,
                    "limits": 90,
                    "efficiency": 75,
                    "confidence": 0.92,
                    "feedback": {"summary": "Recuperado tras reintento."},
                }
            )
        )

    gateway = LlmGateway(test_env["settings"], completion_fn=toggleable_completion)
    app.state.llm_gateway = gateway

    consumer = RabbitMqEventConsumer(
        rabbitmq_url="amqp://unused",
        session_factory=test_env["session_factory"],
        redis_client=test_env["redis_client"],
        transcript_repo=test_env["transcript_repo"],
        llm_gateway=gateway,
        event_publisher=publisher,
    )

    # Attempt 1 via challenge.submitted fails -> PENDING_DEFERRED + retry #1 (5s)
    handled1 = await consumer.handle_envelope(
        {
            "event_id": str(uuid4()),
            "event_type": "challenge.submitted",
            "correlation_id": "cid-retry-1",
            "payload": {
                "submission_id": submission_id,
                "course_id": course_id,
                "challenge_id": challenge_id,
                "user_id": STUDENT_USER_ID,
                "status": "PASSED",
                "practice_mode": False,
            },
        }
    )
    assert handled1 is True
    assert len(publisher.retries) == 1
    assert publisher.retries[0]["attempt_count"] == 1

    internal_headers = {"X-Gateway-Secret": TEST_GATEWAY_SECRET}
    pending_summary = await client.get(
        f"/api/v1/ai/internal/courses/{course_id}/deferred-scores/pending",
        headers=internal_headers,
    )
    assert pending_summary.status_code == 200
    assert pending_summary.json()["hasPending"] is True
    assert pending_summary.json()["pendingCount"] == 1

    # Attempt 2 (30s) & Attempt 3 (120s) fail -> PENDING_DEFERRED
    for expected_attempt in (2, 3):
        await consumer.handle_envelope(
            {
                "event_id": str(uuid4()),
                "event_type": "ai.evaluation.retry",
                "correlation_id": f"cid-retry-{expected_attempt}",
                "payload": {
                    "submission_id": submission_id,
                    "course_id": course_id,
                    "challenge_id": challenge_id,
                    "user_id": STUDENT_USER_ID,
                    "attempt_count": expected_attempt - 1,
                },
            }
        )
        assert publisher.retries[-1]["attempt_count"] == expected_attempt

    # Attempt 4 fails -> FAILED_DLQ + dlq emission
    await consumer.handle_envelope(
        {
            "event_id": str(uuid4()),
            "event_type": "ai.evaluation.retry",
            "correlation_id": "cid-retry-4",
            "payload": {
                "submission_id": submission_id,
                "course_id": course_id,
                "challenge_id": challenge_id,
                "user_id": STUDENT_USER_ID,
                "attempt_count": 3,
            },
        }
    )
    assert len(publisher.dlqs) == 1
    assert publisher.dlqs[0]["attempt_count"] == 4

    # Inbox access checks
    student_pending = await client.get(
        f"/api/v1/ai/courses/{course_id}/evaluations/pending",
        headers=auth_headers(STUDENT_USER_ID, "ALUMNO"),
    )
    assert student_pending.status_code == 403

    admin_inbox = await client.get(
        "/api/v1/ai/admin/evaluations/pending",
        headers=auth_headers(ADMIN_USER_ID, "ADMIN"),
    )
    assert admin_inbox.status_code == 200
    items = admin_inbox.json()["items"]
    assert len(items) == 1
    eval_id = items[0]["id"]
    assert items[0]["status"] == "FAILED_DLQ"
    assert items[0]["attemptCount"] == 4

    # LLM recovers -> manual reprocess completes evaluation & clears pending gate
    llm_should_fail = False
    retry_resp = await client.post(
        f"/api/v1/ai/admin/evaluations/{eval_id}/retry",
        headers=auth_headers(ADMIN_USER_ID, "ADMIN"),
    )
    assert retry_resp.status_code == 200
    assert retry_resp.json()["status"] == "COMPLETED"
    assert retry_resp.json()["modifierPct"] > 0
    assert len(publisher.completed) == 1

    cleared_summary = await client.get(
        f"/api/v1/ai/internal/courses/{course_id}/pending-evaluations",
        headers=internal_headers,
    )
    assert cleared_summary.status_code == 200
    assert cleared_summary.json()["hasPending"] is False
    assert cleared_summary.json()["pendingCount"] == 0


async def test_appeals_lifecycle_override_recalculates_score_and_emits_event(test_env):
    client = test_env["client"]
    app = test_env["app"]
    course_id = test_env["course_id"]
    challenge_id = test_env["challenge_id"]
    submission_id = str(uuid4())
    publisher = RecordingEventPublisher()
    app.state.event_publisher = publisher

    # Evaluate first with default mock LLM
    eval_resp = await client.post(
        "/api/v1/ai/evaluations/evaluate",
        headers=auth_headers(PROFESSOR_USER_ID, "PROFESOR"),
        json={
            "submission_id": submission_id,
            "course_id": course_id,
            "challenge_id": challenge_id,
            "student_user_id": STUDENT_USER_ID,
        },
    )
    assert eval_resp.status_code == 200
    eval_id = eval_resp.json()["id"]
    original_mod = eval_resp.json()["modifierPct"]

    # Another student cannot appeal
    other_student = str(uuid4())
    forbidden_appeal = await client.post(
        f"/api/v1/ai/courses/{course_id}/appeals",
        headers=auth_headers(other_student, "ALUMNO"),
        json={"evaluation_id": eval_id, "reason": "Intento de tercero"},
    )
    assert forbidden_appeal.status_code == 403

    # Owner student creates appeal
    create_resp = await client.post(
        f"/api/v1/ai/courses/{course_id}/appeals",
        headers=auth_headers(STUDENT_USER_ID, "ALUMNO"),
        json={
            "evaluation_id": eval_id,
            "reason": "Mi explicacion paso a paso demuestra autonomia completa.",
        },
    )
    assert create_resp.status_code == 201
    appeal = create_resp.json()
    appeal_id = appeal["id"]
    assert appeal["status"] == "OPEN"
    assert appeal["originalModifierPct"] == original_mod

    # Duplicate open appeal blocked
    dup_resp = await client.post(
        f"/api/v1/ai/courses/{course_id}/appeals",
        headers=auth_headers(STUDENT_USER_ID, "ALUMNO"),
        json={"evaluation_id": eval_id, "reason": "Duplicado"},
    )
    assert dup_resp.status_code == 409

    # Student cannot resolve appeal
    student_resolve = await client.post(
        f"/api/v1/ai/courses/{course_id}/appeals/{appeal_id}/resolve",
        headers=auth_headers(STUDENT_USER_ID, "ALUMNO"),
        json={"decision": "REJECT", "resolution_note": "Auto-aprobacion"},
    )
    assert student_resolve.status_code == 403

    # Professor approves audited override with 100 across all dimensions -> +20.0% PAR-05
    resolve_resp = await client.post(
        f"/api/v1/ai/courses/{course_id}/appeals/{appeal_id}/resolve",
        headers=auth_headers(PROFESSOR_USER_ID, "PROFESOR"),
        json={
            "decision": "APPROVE",
            "resolution_note": "Revisado manualmente en sesion de consulta.",
            "new_scores": {
                "autonomy": 100.0,
                "clarity": 100.0,
                "progression": 100.0,
                "limits": 100.0,
                "efficiency": 100.0,
            },
        },
    )
    assert resolve_resp.status_code == 200
    resolved = resolve_resp.json()
    assert resolved["status"] == "APPROVED_OVERRIDE"
    assert resolved["newFinalScore"] == 100.0
    assert resolved["newModifierPct"] == 20.0
    assert resolved["resolvedBy"] == PROFESSOR_USER_ID

    assert len(publisher.appeals_overridden) == 1
    ev = publisher.appeals_overridden[0]
    assert ev["old_modifier_pct"] == original_mod
    assert ev["new_modifier_pct"] == 20.0

    # Evaluation now reflects OVERRIDDEN state & modifier
    updated_eval = await client.get(
        f"/api/v1/ai/courses/{course_id}/evaluations/submission/{submission_id}",
        headers=auth_headers(STUDENT_USER_ID, "ALUMNO"),
    )
    assert updated_eval.status_code == 200
    assert updated_eval.json()["status"] == "OVERRIDDEN"
    assert updated_eval.json()["modifierPct"] == 20.0

    # Student lists own appeals
    list_resp = await client.get(
        f"/api/v1/ai/courses/{course_id}/appeals",
        headers=auth_headers(STUDENT_USER_ID, "ALUMNO"),
    )
    assert list_resp.status_code == 200
    assert len(list_resp.json()["items"]) == 1
