import json
import re
from datetime import datetime, timezone
from typing import Literal
from uuid import UUID, uuid4

from sqlalchemy.ext.asyncio import AsyncSession

from app.domain.services.model_config_service import ModelConfigService
from app.domain.services.rag_service import RagService
from app.infrastructure.database import AiGeneratedChallenge
from app.infrastructure.llm_gateway import LlmGateway, LlmMessage, LlmUnavailableError

Difficulty = Literal["EASY", "MEDIUM", "HARD"]

_SOLUTION_BLOCK_RE = re.compile(
    r"```[\s\S]{60,}```|^\s*(def|class|function|public\s+static)\s+\w+[\s\S]{40,}",
    re.MULTILINE,
)

_STARTER_BY_LANG = {
    "python": "import sys\n\ndef solve(data: str) -> str:\n    # TODO: implementa tu solucion\n    return ''\n\nif __name__ == '__main__':\n    print(solve(sys.stdin.read().strip()))\n",
    "javascript": "const fs = require('fs');\nfunction solve(data) {\n  // TODO: implementa tu solucion\n  return '';\n}\nconsole.log(solve(fs.readFileSync(0, 'utf8').trim()));\n",
    "java": "import java.util.*;\npublic class Main {\n  public static void main(String[] args) {\n    // TODO: implementa tu solucion\n  }\n}\n",
}


class ChallengeGeneratorService:
    """
    Generador de desafios personalizados de practica LLM (RF-DES-05, PAR-02).
    Utiliza asignacion GENERATOR y contexto RAG opcional del mismo curso.
    Nunca incluye la solucion resuelta en el enunciado.
    """

    def __init__(
        self,
        model_config_service: ModelConfigService | None = None,
        rag_service: RagService | None = None,
    ) -> None:
        self._model_config = model_config_service or ModelConfigService()
        self._rag = rag_service or RagService(self._model_config)

    async def generate_challenge(
        self,
        session: AsyncSession,
        llm_gateway: LlmGateway,
        *,
        course_id: UUID,
        student_user_id: UUID,
        topic: str,
        difficulty: Difficulty,
        language: str = "python",
    ) -> dict:
        clean_topic = topic.strip()[:200]
        lang = (language or "python").strip().lower()[:32]
        assignment = await self._model_config.get_assignment(session, "GENERATOR")
        hits = await self._rag.retrieve_chunks(session, course_id, clean_topic, top_k=2)

        context_note = ""
        if hits:
            context_note = " ".join(h["content"][:180] for h in hits)

        system_prompt = (
            "Eres un diseniador de ejercicios algoritmicos para CodePath. "
            "Responde SOLO en JSON valido con claves: title, statement, starterCode, "
            "testInput, expectedOutput, hints (lista de 2 pistas socraticas). "
            "NUNCA incluyas la solucion final ni codigo resuelto dentro de statement."
        )
        user_prompt = (
            f"Tema: {clean_topic}\nDificultad: {difficulty}\nLenguaje: {lang}\n"
            f"Material del curso: {context_note or '(general)'}"
        )

        model_used = assignment.primary_model
        raw_content = ""
        try:
            resp = await llm_gateway.complete(
                function_name="GENERATOR",
                primary_model=assignment.primary_model,
                provider=assignment.provider,
                model_version=assignment.model_version,
                fallback_models=list(assignment.fallback_models or []),
                messages=[
                    LlmMessage(role="system", content=system_prompt),
                    LlmMessage(role="user", content=user_prompt),
                ],
                temperature=min(assignment.temperature, 0.5),
                max_tokens=min(assignment.max_tokens, 700),
            )
            model_used = resp.model_id
            raw_content = resp.content
        except LlmUnavailableError:
            raw_content = ""

        payload = self._parse_or_fallback(raw_content, clean_topic, difficulty, lang, hits)

        anti_leak_applied = False
        if _SOLUTION_BLOCK_RE.search(payload["statement"]):
            anti_leak_applied = True
            payload["statement"] = (
                f"Practica guiada sobre {clean_topic} ({difficulty}). "
                "Lee la entrada estandar, procesa el caso solicitado e imprime la salida exacta. "
                "Disenia tu propia estrategia paso a paso sin asumir codigo pre-resuelto."
            )

        record = AiGeneratedChallenge(
            id=uuid4(),
            course_id=course_id,
            student_user_id=student_user_id,
            topic=clean_topic,
            difficulty=difficulty,
            language=lang,
            title=payload["title"][:200],
            payload_json=payload,
            model_id=model_used,
            model_version=assignment.model_version,
            anti_leak_applied=anti_leak_applied,
            created_at=datetime.now(timezone.utc),
        )
        session.add(record)
        await session.commit()

        return {
            "generationId": str(record.id),
            **payload,
            "modelUsed": model_used,
            "modelVersion": assignment.model_version,
            "antiLeakApplied": anti_leak_applied,
            "ragCitations": [
                {"documentTitle": h["documentTitle"], "chunkIndex": h["chunkIndex"]}
                for h in hits
            ],
        }

    def _parse_or_fallback(
        self,
        raw_content: str,
        topic: str,
        difficulty: Difficulty,
        language: str,
        hits: list[dict],
    ) -> dict:
        if raw_content and not raw_content.startswith("[mock/"):
            try:
                parsed = json.loads(raw_content.strip())
                if isinstance(parsed, dict) and parsed.get("title") and parsed.get("statement"):
                    hints = parsed.get("hints")
                    return {
                        "title": str(parsed["title"])[:200],
                        "statement": str(parsed["statement"])[:4000],
                        "difficulty": difficulty,
                        "language": language,
                        "starterCode": str(
                            parsed.get("starterCode") or _STARTER_BY_LANG.get(language, _STARTER_BY_LANG["python"])
                        ),
                        "testInput": str(parsed.get("testInput") or "3\n1 2 3\n"),
                        "expectedOutput": str(parsed.get("expectedOutput") or "6"),
                        "hints": [str(h) for h in hints[:3]] if isinstance(hints, list) and hints else [
                            "Identifica que entrada recibis y cual es el caso base."
                        ],
                    }
            except (ValueError, TypeError):
                pass

        ref_hint = (
            f"Basado en '{hits[0]['documentTitle']}', repasa los conceptos clave antes de programar."
            if hits
            else "Divide el problema en lectura, transformacion y salida."
        )
        return {
            "title": f"Practica {difficulty.title()}: {topic}"[:200],
            "statement": (
                f"Ejercicio personalizado de practica ({difficulty}) sobre '{topic}'. "
                "Dada una secuencia de enteros separados por espacios en la entrada estandar "
                "(primera linea: cantidad N; segunda linea: los N valores), calcula e imprime "
                "la suma total de los elementos."
            ),
            "difficulty": difficulty,
            "language": language,
            "starterCode": _STARTER_BY_LANG.get(language, _STARTER_BY_LANG["python"]),
            "testInput": "4\n2 4 6 8\n",
            "expectedOutput": "20",
            "hints": [
                ref_hint,
                "Verifica como convertir cada token de texto a entero antes de acumularlo.",
            ],
        }
