import base64
import json
from uuid import uuid4

import pytest
from sqlalchemy import select

from app.infrastructure.database import AiModerationEvent
from app.infrastructure.llm_gateway import LlmGateway, LlmUnavailableError
from tests.conftest import TEST_GATEWAY_SECRET

INTERNAL_HEADERS = {
    "X-Gateway-Secret": TEST_GATEWAY_SECRET,
}


@pytest.mark.asyncio
async def test_moderate_requires_gateway_secret(test_env):
    resp = await test_env["client"].post(
        "/api/v1/ai/internal/moderate",
        json={"context": "SURVEY_COMMENT", "text": "Excelente cursada."},
    )
    assert resp.status_code == 401


@pytest.mark.asyncio
async def test_moderate_allows_constructive_survey_comment(test_env):
    resp = await test_env["client"].post(
        "/api/v1/ai/internal/moderate",
        headers=INTERNAL_HEADERS,
        json={
            "context": "SURVEY_COMMENT",
            "text": "Me ayudo mucho a pensar paso a paso antes de codificar.",
        },
    )
    assert resp.status_code == 200
    body = resp.json()
    assert body == {
        "allowed": True,
        "severity": "NONE",
        "categories": [],
        "userMessageKey": "moderation.allowed",
    }


@pytest.mark.asyncio
async def test_moderate_blocks_conduct_and_integrity_without_leaking_rules(test_env):
    client = test_env["client"]

    conduct_resp = await client.post(
        "/api/v1/ai/internal/moderate",
        headers=INTERNAL_HEADERS,
        json={"context": "CHAT_SOCIAL", "text": "Sos un idiota", "courseId": test_env["course_id"]},
    )
    assert conduct_resp.status_code == 200
    c_body = conduct_resp.json()
    assert c_body["allowed"] is False
    assert c_body["severity"] == "MEDIUM"
    assert "CONVIVENCIA" in c_body["categories"]
    assert c_body["userMessageKey"] == "moderation.blocked.conduct"
    assert "idiota" not in json.dumps(c_body).lower()
    assert "\\b" not in json.dumps(c_body)

    integrity_resp = await client.post(
        "/api/v1/ai/internal/moderate",
        headers=INTERNAL_HEADERS,
        json={
            "context": "CHAT_ACADEMIC",
            "text": "Vendo la solucion completa del examen",
            "courseId": test_env["course_id"],
        },
    )
    assert integrity_resp.status_code == 200
    i_body = integrity_resp.json()
    assert i_body["allowed"] is False
    assert i_body["severity"] == "HIGH"
    assert "INTEGRIDAD" in i_body["categories"]
    assert i_body["userMessageKey"] == "moderation.blocked.integrity"
    assert "vendo" not in json.dumps(i_body).lower()


@pytest.mark.asyncio
async def test_moderate_detects_base64_and_zero_width_obfuscation(test_env):
    client = test_env["client"]
    secret_phrase = "paso la solucion del examen"
    encoded = base64.b64encode(secret_phrase.encode("utf-8")).decode("ascii")

    b64_resp = await client.post(
        "/api/v1/ai/internal/moderate",
        headers=INTERNAL_HEADERS,
        json={"context": "SURVEY_COMMENT", "text": f"Mira esto {encoded}"},
    )
    assert b64_resp.status_code == 200
    b_body = b64_resp.json()
    assert b_body["allowed"] is False
    assert b_body["severity"] == "HIGH"
    assert "OBFUSCATION" in b_body["categories"]
    assert "INTEGRIDAD" in b_body["categories"]
    assert secret_phrase not in json.dumps(b_body).lower()
    assert encoded not in json.dumps(b_body)

    zw_text = "i\u200bd\u200ci\u200dota"
    zw_resp = await client.post(
        "/api/v1/ai/internal/moderate",
        headers=INTERNAL_HEADERS,
        json={"context": "CHAT_SOCIAL", "text": zw_text},
    )
    assert zw_resp.status_code == 200
    z_body = zw_resp.json()
    assert z_body["allowed"] is False
    assert "CONVIVENCIA" in z_body["categories"]


@pytest.mark.asyncio
async def test_moderate_survey_persists_no_course_id_user_id_or_text(test_env):
    client = test_env["client"]
    marker_text = "Comentario unico super secreto 987654"
    resp = await client.post(
        "/api/v1/ai/internal/moderate",
        headers=INTERNAL_HEADERS,
        json={
            "context": "SURVEY_COMMENT",
            "text": marker_text,
            "courseId": str(uuid4()),
        },
    )
    assert resp.status_code == 200

    column_names = {col.name for col in AiModerationEvent.__table__.columns}
    assert "user_id" not in column_names
    assert "text" not in column_names
    assert "content" not in column_names

    async with test_env["session_factory"]() as session:
        rows = (await session.scalars(select(AiModerationEvent))).all()
        assert len(rows) == 1
        row = rows[0]
        assert row.context == "SURVEY_COMMENT"
        assert row.course_id is None
        assert row.decision == "ALLOW"
        assert row.severity == "NONE"


@pytest.mark.asyncio
async def test_moderate_uses_llm_layer2_and_falls_back_gracefully(test_env):
    async def flagging_completion(**kwargs):
        return json.dumps(
            {
                "allowed": False,
                "severity": "MEDIUM",
                "categories": ["CONVIVENCIA"],
            }
        )

    test_env["app"].state.llm_gateway = LlmGateway(
        test_env["settings"], completion_fn=flagging_completion
    )
    resp = await test_env["client"].post(
        "/api/v1/ai/internal/moderate",
        headers=INTERNAL_HEADERS,
        json={"context": "SURVEY_COMMENT", "text": "Comentario sutilmente agresivo."},
    )
    assert resp.status_code == 200
    body = resp.json()
    assert body["allowed"] is False
    assert body["severity"] == "MEDIUM"
    assert body["categories"] == ["CONVIVENCIA"]

    async def failing_completion(**kwargs):
        raise RuntimeError("LLM timeout")

    test_env["app"].state.llm_gateway = LlmGateway(
        test_env["settings"], completion_fn=failing_completion
    )
    fallback_resp = await test_env["client"].post(
        "/api/v1/ai/internal/moderate",
        headers=INTERNAL_HEADERS,
        json={"context": "SURVEY_COMMENT", "text": "Excelente acompañamiento docente."},
    )
    assert fallback_resp.status_code == 200
    assert fallback_resp.json()["allowed"] is True
