import pytest

from app.core.config import Settings
from app.infrastructure.llm_gateway import LlmGateway, LlmMessage, LlmUnavailableError
from tests.conftest import ADMIN_USER_ID, auth_headers


async def test_lists_all_five_default_ai_functions(test_env):
    client = test_env["client"]
    resp = await client.get("/api/v1/ai/admin/models", headers=auth_headers())
    assert resp.status_code == 200
    items = resp.json()["items"]
    assert [i["functionName"] for i in items] == [
        "TUTOR",
        "EVALUATOR",
        "MODERATOR",
        "GENERATOR",
        "RAG",
    ]
    evaluator = next(i for i in items if i["functionName"] == "EVALUATOR")
    assert evaluator["fallbackModels"] == []


async def test_evaluator_rejects_fallback_models_and_never_falls_back(test_env):
    client = test_env["client"]
    resp = await client.put(
        "/api/v1/ai/admin/models/EVALUATOR",
        headers=auth_headers(),
        json={
            "primary_model": "openai/gpt-4o",
            "provider": "openai",
            "model_version": "2026-08",
            "fallback_models": ["anthropic/claude-3-5-sonnet"],
            "reason": "Intento invalido de fallback en evaluador",
        },
    )
    assert resp.status_code == 400
    assert resp.json()["error"] == "EVALUATOR_SINGLE_MODEL_ONLY"

    calls: list[str] = []

    async def failing_completion(**kwargs):
        calls.append(kwargs["model"])
        raise RuntimeError("provider timeout")

    gateway = LlmGateway(Settings(llm_mock_mode=False), completion_fn=failing_completion)
    with pytest.raises(LlmUnavailableError):
        await gateway.complete(
            function_name="EVALUATOR",
            primary_model="openai/gpt-4o",
            provider="openai",
            model_version="2026-08",
            fallback_models=["anthropic/claude-3-5-sonnet"],
            messages=[LlmMessage(role="user", content="eval")],
        )
    assert calls == ["openai/gpt-4o"]


async def test_admin_hot_swap_creates_immutable_audit_and_changes_provider(test_env):
    client = test_env["client"]
    update_resp = await client.put(
        "/api/v1/ai/admin/models/TUTOR",
        headers=auth_headers(correlation_id="cid-swap-1"),
        json={
            "primary_model": "anthropic/claude-3-5-sonnet",
            "provider": "anthropic",
            "model_version": "2026-10",
            "fallback_models": ["openai/gpt-4o-mini"],
            "temperature": 0.25,
            "max_tokens": 1500,
            "active": True,
            "reason": "Cambio de proveedor principal por mejor razonamiento socratico",
        },
    )
    assert update_resp.status_code == 200
    updated = update_resp.json()
    assert updated["primaryModel"] == "anthropic/claude-3-5-sonnet"
    assert updated["provider"] == "anthropic"
    assert updated["fallbackModels"] == ["openai/gpt-4o-mini"]
    assert updated["updatedBy"] == ADMIN_USER_ID

    audit_resp = await client.get(
        "/api/v1/ai/admin/models/audit?functionName=TUTOR",
        headers=auth_headers(),
    )
    assert audit_resp.status_code == 200
    entries = audit_resp.json()["items"]
    assert len(entries) == 1
    assert entries[0]["functionName"] == "TUTOR"
    assert entries[0]["previousConfig"]["provider"] == "mock"
    assert entries[0]["newConfig"]["provider"] == "anthropic"
    assert entries[0]["reason"] == "Cambio de proveedor principal por mejor razonamiento socratico"
    assert entries[0]["correlationId"] == "cid-swap-1"

    called_models: list[str] = []

    async def fallback_completion(**kwargs):
        called_models.append(kwargs["model"])
        if kwargs["model"] == "anthropic/claude-3-5-sonnet":
            raise RuntimeError("primary down")
        return {"choices": [{"message": {"content": "Pista desde fallback"}}]}

    gw = LlmGateway(Settings(llm_mock_mode=False), completion_fn=fallback_completion)
    llm_res = await gw.complete(
        function_name="TUTOR",
        primary_model=updated["primaryModel"],
        provider=updated["provider"],
        model_version=updated["modelVersion"],
        fallback_models=updated["fallbackModels"],
        messages=[LlmMessage(role="user", content="Como recorro un grafo?")],
    )
    assert called_models == ["anthropic/claude-3-5-sonnet", "openai/gpt-4o-mini"]
    assert llm_res.fallback_used is True
    assert llm_res.model_id == "openai/gpt-4o-mini"
    assert llm_res.provider == "openai"
    assert llm_res.content == "Pista desde fallback"
