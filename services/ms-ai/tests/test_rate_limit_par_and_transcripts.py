from uuid import UUID

import pytest

from app.core.errors import DomainError
from tests.conftest import PROF_USER_ID, STUDENT_A_ID, STUDENT_B_ID, auth_headers


async def test_redis_rate_limit_blocks_exceeding_minute_quota(test_env):
    redis_client = test_env["redis_client"]
    student_uuid = UUID(STUDENT_A_ID)

    for _ in range(3):
        info = await redis_client.check_rate_limit(student_uuid, scope="tutor")
        assert info["minuteRemaining"] >= 0

    with pytest.raises(DomainError) as exc_info:
        await redis_client.check_rate_limit(student_uuid, scope="tutor")

    assert exc_info.value.status_code == 429
    assert exc_info.value.error_code == "AI_RATE_LIMIT_EXCEEDED"
    assert exc_info.value.headers.get("Retry-After") == "60"


async def test_redis_dual_parameter_reader_reads_single_all_and_defaults(test_env):
    redis_client = test_env["redis_client"]
    fake_redis = test_env["fake_redis"]

    assert await redis_client.get_par11_anti_leak_threshold() == 70.0
    assert await redis_client.get_par05_modifier_percent() == 20.0

    await fake_redis.set(
        "codepath:config:par:all",
        '[{"code":"PAR-11","value":65},{"code":"PAR-05","value":25}]',
    )
    assert await redis_client.get_par11_anti_leak_threshold() == 65.0
    assert await redis_client.get_par05_modifier_percent() == 25.0

    await redis_client.put_parameter_value("PAR-11", "75")
    assert await redis_client.get_par11_anti_leak_threshold() == 75.0


async def test_mongo_transcripts_persist_metadata_and_enforce_student_isolation(test_env):
    repo = test_env["transcript_repo"]
    client = test_env["client"]
    course_id = UUID(test_env["course_id"])
    challenge_id = UUID(test_env["challenge_id"])

    await repo.append_interaction(
        session_id="sess-a-1",
        course_id=course_id,
        challenge_id=challenge_id,
        student_user_id=UUID(STUDENT_A_ID),
        risk_level="MEDIUM",
        challenge_subtype="ALGORITHMS",
        user_message="No entiendo como manejar el caso base",
        assistant_message="Pensa que entrada minima resuelve el problema sin recursion.",
        model_id="mock/codepath-tutor-v1",
        provider="mock",
        model_version="2026.1",
        fallback_used=False,
        leak_blocked=False,
        similarity_pct=12.4,
        jailbreak_flagged=False,
        latency_ms=42,
        correlation_id="cid-tr-a",
    )
    await repo.append_interaction(
        session_id="sess-b-1",
        course_id=course_id,
        challenge_id=challenge_id,
        student_user_id=UUID(STUDENT_B_ID),
        risk_level="HIGH",
        challenge_subtype="FIND_THE_BUG",
        user_message="Donde falla mi loop?",
        assistant_message="Revisa la condicion de corte del indice.",
        model_id="mock/codepath-tutor-v1",
        provider="mock",
        model_version="2026.1",
        fallback_used=False,
        leak_blocked=False,
        similarity_pct=18.0,
        jailbreak_flagged=False,
        latency_ms=35,
        correlation_id="cid-tr-b",
    )

    resp_student = await client.get(
        f"/api/v1/ai/courses/{course_id}/transcripts?studentId={STUDENT_B_ID}",
        headers=auth_headers(user_id=STUDENT_A_ID, role="ALUMNO"),
    )
    assert resp_student.status_code == 200
    student_items = resp_student.json()["items"]
    assert len(student_items) == 1
    assert student_items[0]["student_user_id"] == STUDENT_A_ID
    assert student_items[0]["risk_level"] == "MEDIUM"
    assert student_items[0]["messages"][1]["model_id"] == "mock/codepath-tutor-v1"

    resp_prof = await client.get(
        f"/api/v1/ai/courses/{course_id}/transcripts",
        headers=auth_headers(user_id=PROF_USER_ID, role="PROFESOR"),
    )
    assert resp_prof.status_code == 200
    assert len(resp_prof.json()["items"]) == 2


async def test_challenge_reference_solution_is_protected_from_students(test_env):
    client = test_env["client"]
    challenge_id = test_env["challenge_id"]
    course_id = test_env["course_id"]

    resp_forbidden = await client.put(
        f"/api/v1/ai/challenges/{challenge_id}/reference",
        headers=auth_headers(user_id=STUDENT_A_ID, role="ALUMNO"),
        json={"reference_solution": "def solve(): return 42"},
    )
    assert resp_forbidden.status_code == 403
    assert resp_forbidden.json()["error"] == "REFERENCE_ACCESS_FORBIDDEN"

    resp_ok = await client.put(
        f"/api/v1/ai/challenges/{challenge_id}/reference",
        headers=auth_headers(user_id=PROF_USER_ID, role="PROFESOR"),
        json={
            "course_id": course_id,
            "reference_solution": "def solve(nums):\n    return sum(nums)\n",
            "language": "python",
            "topic_keywords": ["listas", "acumulador"],
        },
    )
    assert resp_ok.status_code == 200
    assert resp_ok.json()["language"] == "python"

    resp_get_forbidden = await client.get(
        f"/api/v1/ai/challenges/{challenge_id}/reference",
        headers=auth_headers(user_id=STUDENT_A_ID, role="ALUMNO"),
    )
    assert resp_get_forbidden.status_code == 403
