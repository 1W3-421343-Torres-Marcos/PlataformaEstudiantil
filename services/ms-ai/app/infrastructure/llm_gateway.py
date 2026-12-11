import time
from collections.abc import Awaitable, Callable
from dataclasses import dataclass
from typing import Any

import litellm

from app.core.config import Settings

litellm.suppress_debug_info = True


class LlmUnavailableError(RuntimeError):
    """Raised when the configured LLM (and any allowed fallbacks) cannot respond."""


@dataclass(frozen=True)
class LlmMessage:
    role: str
    content: str


@dataclass(frozen=True)
class LlmResponse:
    content: str
    model_id: str
    provider: str
    model_version: str
    fallback_used: bool
    latency_ms: int


CompletionFn = Callable[..., Awaitable[Any]]


class LlmGateway:
    """
    Capa agnostica multi-LLM basada en LiteLLM.
    - EVALUATOR ejecuta estrictamente un unico modelo activo (sin fallback multi-modelo).
    - TUTOR, MODERATOR, GENERATOR y RAG admiten pool de fallback ordenado.
    """

    def __init__(
        self,
        settings: Settings,
        completion_fn: CompletionFn | None = None,
    ) -> None:
        self._settings = settings
        self._completion_fn = completion_fn or litellm.acompletion

    async def complete(
        self,
        *,
        function_name: str,
        primary_model: str,
        provider: str,
        model_version: str,
        fallback_models: list[str],
        messages: list[LlmMessage],
        temperature: float = 0.2,
        max_tokens: int = 1024,
    ) -> LlmResponse:
        fn_upper = function_name.strip().upper()
        candidates = [primary_model]
        if fn_upper != "EVALUATOR":
            candidates.extend(m for m in fallback_models if m and m != primary_model)

        last_error: Exception | None = None
        for idx, model_name in enumerate(candidates):
            started = time.perf_counter()
            try:
                content = await self._invoke_single(
                    function_name=fn_upper,
                    model_name=model_name,
                    provider=provider,
                    messages=messages,
                    temperature=temperature,
                    max_tokens=max_tokens,
                )
                latency_ms = max(1, int((time.perf_counter() - started) * 1000))
                resolved_provider = model_name.split("/", 1)[0] if "/" in model_name else provider
                return LlmResponse(
                    content=content,
                    model_id=model_name,
                    provider=resolved_provider,
                    model_version=model_version,
                    fallback_used=idx > 0,
                    latency_ms=latency_ms,
                )
            except Exception as exc:  # noqa: BLE001
                last_error = exc
                if fn_upper == "EVALUATOR":
                    break

        raise LlmUnavailableError(
            f"No se pudo completar la llamada LLM para {fn_upper}: {last_error}"
        ) from last_error

    async def _invoke_single(
        self,
        *,
        function_name: str,
        model_name: str,
        provider: str,
        messages: list[LlmMessage],
        temperature: float,
        max_tokens: int,
    ) -> str:
        is_mock = (
            self._settings.llm_mock_mode
            or provider.strip().lower() == "mock"
            or model_name.startswith("mock/")
        )
        if is_mock and self._completion_fn is litellm.acompletion:
            return self._deterministic_mock_reply(function_name, model_name, messages)

        payload = [{"role": m.role, "content": m.content} for m in messages]
        kwargs: dict[str, Any] = {
            "model": model_name,
            "messages": payload,
            "temperature": temperature,
            "max_tokens": max_tokens,
            "timeout": self._settings.llm_timeout_seconds,
        }
        if self._settings.llm_api_key:
            kwargs["api_key"] = self._settings.llm_api_key

        raw = await self._completion_fn(**kwargs)
        if isinstance(raw, str):
            return raw
        choices = getattr(raw, "choices", None)
        if choices is None and isinstance(raw, dict):
            choices = raw.get("choices")
        if choices:
            first = choices[0]
            msg = getattr(first, "message", None)
            if msg is None and isinstance(first, dict):
                msg = first.get("message", {})
            content = getattr(msg, "content", None) if not isinstance(msg, dict) else msg.get("content")
            if content is not None:
                return str(content)
        raise LlmUnavailableError(f"Respuesta vacia de modelo {model_name}")

    @staticmethod
    def _deterministic_mock_reply(
        function_name: str, model_name: str, messages: list[LlmMessage]
    ) -> str:
        last_user = next(
            (m.content for m in reversed(messages) if m.role == "user"),
            "",
        ).strip()
        if function_name == "TUTOR":
            return (
                f"[{model_name}] Guia socratica: revisa las precondiciones y casos borde "
                f"de tu enfoque sobre '{last_user[:80]}'."
            )
        if function_name == "EVALUATOR":
            import json

            return json.dumps(
                {
                    "autonomy": 82.0,
                    "clarity": 78.0,
                    "progression": 80.0,
                    "limits": 90.0,
                    "efficiency": 76.0,
                    "confidence": 0.88,
                    "feedback": {
                        "summary": "Buena autonomia y progresion socratica durante la resolucion.",
                        "strengths": ["Formulacion clara de hipotesis", "Respeto del perimetro"],
                        "improvements": ["Validar casos limite antes de ejecutar"],
                    },
                },
                ensure_ascii=False,
            )
        return f"[{model_name}] OK"
