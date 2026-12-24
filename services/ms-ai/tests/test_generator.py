import json

import pytest

from app.infrastructure.llm_gateway import LlmGateway
from tests.conftest import PROF_USER_ID, STUDENT_A_ID, TEST_GATEWAY_SECRET, auth_headers


@pytest.mark.asyncio
async def test_generator_fallback_rag_context_and_anti_leak(test_env):
    client = test_env["client"]
    course_id = test_env["course_id"]

    # Seed one RAG doc so generator cites it in hints
    ing = await client.post(
        f"/api/v1/ai/courses/{course_id}/rag/documents",
        headers=auth_headers(PROF_USER_ID, "PROFESOR"),
        json={
            "title": "Apunte de Arreglos y Acumuladores",
            "sourceType": "GUIDE",
            "content": "Los acumuladores permiten sumar elementos de un arreglo en una sola pasada O(n).",
        },
    )
    assert ing.status_code == 200

    # 1. Mock mode fallback produces deterministic valid exercise with RAG citation
    resp = await client.post(
        "/api/v1/ai/internal/generator/challenge",
        headers={"X-Gateway-Secret": TEST_GATEWAY_SECRET},
        json={
            "courseId": course_id,
            "studentUserId": STUDENT_A_ID,
            "topic": "Arreglos y acumuladores",
            "difficulty": "MEDIUM",
            "language": "python",
        },
    )
    assert resp.status_code == 200
    body = resp.json()
    assert body["difficulty"] == "MEDIUM"
    assert body["language"] == "python"
    assert body["expectedOutput"] == "20"
    assert len(body["hints"]) >= 1
    assert len(body["ragCitations"]) == 1
    assert body["antiLeakApplied"] is False

    # 2. Anti-leak guardrail strips code solution blocks leaked inside statement
    async def leaking_json_completion(**kwargs):
        return json.dumps(
            {
                "title": "Desafio con fuga",
                "statement": "Resuelve esto asi:\ndef solve(data):\n    return str(sum(map(int, data.split())))\n",
                "starterCode": "print('')",
                "testInput": "1 2\n",
                "expectedOutput": "3",
                "hints": ["Usa split"],
            }
        )

    test_env["app"].state.llm_gateway = LlmGateway(
        test_env["settings"], completion_fn=leaking_json_completion
    )
    leak_resp = await client.post(
        "/api/v1/ai/internal/generator/challenge",
        headers={"X-Gateway-Secret": TEST_GATEWAY_SECRET},
        json={
            "courseId": course_id,
            "studentUserId": STUDENT_A_ID,
            "topic": "Sumas",
            "difficulty": "EASY",
            "language": "python",
        },
    )
    assert leak_resp.status_code == 200
    leak_body = leak_resp.json()
    assert leak_body["antiLeakApplied"] is True
    assert "def solve" not in leak_body["statement"]
