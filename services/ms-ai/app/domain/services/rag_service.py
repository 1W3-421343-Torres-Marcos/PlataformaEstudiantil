import hashlib
import math
import re
from datetime import datetime, timezone
from typing import Literal
from uuid import UUID, uuid4

from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.errors import DomainError
from app.core.security import AuthenticatedUser, Role
from app.domain.services.jailbreak_detector import detect_jailbreak
from app.domain.services.model_config_service import ModelConfigService
from app.infrastructure.database import CourseRagChunk, CourseRagDocument
from app.infrastructure.llm_gateway import LlmGateway, LlmMessage, LlmUnavailableError

SourceType = Literal["SYLLABUS", "SLIDES", "GUIDE", "NOTES"]
_EMBED_DIM = 64
_CHUNK_SIZE = 420
_CHUNK_OVERLAP = 60

_CODE_SOLUTION_RE = re.compile(r"```[\s\S]{80,}```|^\s*def\s+\w+\([^)]*\):[\s\S]{40,}", re.MULTILINE)


def compute_embedding(text: str) -> list[float]:
    """Deterministic normalized 64-dim trigram hashing embedding for portable RAG tests & mock mode."""
    vec = [0.0] * _EMBED_DIM
    normalized = re.sub(r"\s+", " ", (text or "").lower()).strip()
    if not normalized:
        return vec
    tokens = re.findall(r"[a-z0-9áéíóúñ]{2,}", normalized)
    features = list(tokens)
    for token in tokens:
        if len(token) >= 3:
            features.extend(token[i : i + 3] for i in range(len(token) - 2))
    for feat in features:
        digest = hashlib.blake2b(feat.encode("utf-8"), digest_size=4).digest()
        idx = int.from_bytes(digest, "little") % _EMBED_DIM
        vec[idx] += 1.0
    norm = math.sqrt(sum(v * v for v in vec)) or 1.0
    return [round(v / norm, 6) for v in vec]


def cosine_similarity(a: list[float], b: list[float]) -> float:
    if not a or not b or len(a) != len(b):
        return 0.0
    dot = sum(x * y for x, y in zip(a, b))
    na = math.sqrt(sum(x * x for x in a))
    nb = math.sqrt(sum(y * y for y in b))
    if na == 0.0 or nb == 0.0:
        return 0.0
    return dot / (na * nb)


def chunk_text(text: str, size: int = _CHUNK_SIZE, overlap: int = _CHUNK_OVERLAP) -> list[str]:
    clean = re.sub(r"\s+", " ", (text or "").strip())
    if not clean:
        return []
    chunks: list[str] = []
    start = 0
    while start < len(clean):
        end = min(len(clean), start + size)
        chunks.append(clean[start:end].strip())
        if end >= len(clean):
            break
        start = max(start + 1, end - overlap)
    return chunks


class RagService:
    """
    Pipeline RAG pedagogico por curso (pgvector) para respuestas @agente (RF-IA-08, RF-CHT-05).
    Nunca cruza cursos y nunca entrega soluciones resueltas.
    """

    def __init__(self, model_config_service: ModelConfigService | None = None) -> None:
        self._model_config = model_config_service or ModelConfigService()

    async def ingest_document(
        self,
        session: AsyncSession,
        *,
        course_id: UUID,
        title: str,
        source_type: SourceType,
        content: str,
        actor: AuthenticatedUser,
    ) -> dict:
        if actor.role not in (Role.ADMIN, Role.PROFESOR):
            raise DomainError(403, "RAG_STAFF_REQUIRED", "Solo ADMIN o PROFESOR pueden indexar material del curso.")
        chunks = chunk_text(content)
        if not chunks:
            raise DomainError(400, "RAG_CONTENT_EMPTY", "El documento no contiene texto indexable.")

        now = datetime.now(timezone.utc)
        doc = CourseRagDocument(
            id=uuid4(),
            course_id=course_id,
            title=title.strip(),
            source_type=source_type,
            uploaded_by=actor.user_id,
            active=True,
            created_at=now,
        )
        session.add(doc)
        await session.flush()

        for idx, chunk_str in enumerate(chunks):
            session.add(
                CourseRagChunk(
                    id=uuid4(),
                    document_id=doc.id,
                    course_id=course_id,
                    chunk_index=idx,
                    content=chunk_str,
                    embedding_json=compute_embedding(chunk_str),
                    created_at=now,
                )
            )
        await session.commit()
        return self._serialize_doc(doc, len(chunks))

    async def list_documents(self, session: AsyncSession, course_id: UUID) -> list[dict]:
        docs = (
            await session.scalars(
                select(CourseRagDocument)
                .where(CourseRagDocument.course_id == course_id, CourseRagDocument.active.is_(True))
                .order_by(CourseRagDocument.created_at.desc())
            )
        ).all()
        result: list[dict] = []
        for doc in docs:
            chunk_count = len(
                (
                    await session.scalars(
                        select(CourseRagChunk.id).where(CourseRagChunk.document_id == doc.id)
                    )
                ).all()
            )
            result.append(self._serialize_doc(doc, chunk_count))
        return result

    async def soft_delete_document(
        self, session: AsyncSession, course_id: UUID, document_id: UUID, actor: AuthenticatedUser
    ) -> dict:
        if actor.role not in (Role.ADMIN, Role.PROFESOR):
            raise DomainError(403, "RAG_STAFF_REQUIRED", "Solo ADMIN o PROFESOR pueden desactivar material.")
        doc = (
            await session.scalars(
                select(CourseRagDocument).where(
                    CourseRagDocument.id == document_id,
                    CourseRagDocument.course_id == course_id,
                )
            )
        ).first()
        if doc is None:
            raise DomainError(404, "RAG_DOCUMENT_NOT_FOUND", "Documento no encontrado.")
        doc.active = False
        await session.commit()
        return self._serialize_doc(doc, 0)

    async def retrieve_chunks(
        self, session: AsyncSession, course_id: UUID, query: str, top_k: int = 3
    ) -> list[dict]:
        q_vec = compute_embedding(query)
        rows = (
            await session.execute(
                select(CourseRagChunk, CourseRagDocument.title)
                .join(CourseRagDocument, CourseRagChunk.document_id == CourseRagDocument.id)
                .where(
                    CourseRagChunk.course_id == course_id,
                    CourseRagDocument.course_id == course_id,
                    CourseRagDocument.active.is_(True),
                )
            )
        ).all()
        scored = []
        for chunk, doc_title in rows:
            score = cosine_similarity(q_vec, list(chunk.embedding_json or []))
            scored.append(
                {
                    "documentId": str(chunk.document_id),
                    "documentTitle": doc_title,
                    "chunkIndex": chunk.chunk_index,
                    "content": chunk.content,
                    "score": round(score, 4),
                }
            )
        scored.sort(key=lambda item: item["score"], reverse=True)
        return scored[:top_k]

    async def ask(
        self,
        session: AsyncSession,
        llm_gateway: LlmGateway,
        *,
        course_id: UUID,
        question: str,
        top_k: int = 3,
    ) -> dict:
        if detect_jailbreak(question).detected:
            return {
                "answer": "Puedo orientarte sobre los conceptos y apuntes del curso. ¿Que tema queres revisar?",
                "citations": [],
                "modelUsed": "guardrail",
                "antiLeakApplied": False,
            }

        hits = await self.retrieve_chunks(session, course_id, question, top_k=top_k)
        assignment = await self._model_config.get_assignment(session, "RAG")
        context_block = "\n".join(
            f"[{h['documentTitle']} #{h['chunkIndex']}] {h['content']}" for h in hits
        )
        system_prompt = (
            "Eres @agente, el asistente academico de CodePath basado exclusivamente en el material "
            "del curso. Responde con orientacion conceptual y preguntas socraticas. "
            "NUNCA entregues la solucion final ni bloques completos de codigo resuelto."
        )
        user_prompt = (
            f"Material del curso:\n{context_block or '(Sin documentos indexados)'}\n\n"
            f"Consulta:\n{question[:1500]}"
        )

        model_used = assignment.primary_model
        raw_answer = ""
        try:
            resp = await llm_gateway.complete(
                function_name="RAG",
                primary_model=assignment.primary_model,
                provider=assignment.provider,
                model_version=assignment.model_version,
                fallback_models=list(assignment.fallback_models or []),
                messages=[
                    LlmMessage(role="system", content=system_prompt),
                    LlmMessage(role="user", content=user_prompt),
                ],
                temperature=0.2,
                max_tokens=min(assignment.max_tokens, 512),
            )
            model_used = resp.model_id
            raw_answer = resp.content
        except LlmUnavailableError:
            raw_answer = ""

        # En modo mock/fallback, devolver guia socratica fundamentada en el material recuperado.
        if not raw_answer or raw_answer.startswith("[mock/"):
            if hits:
                snippet = hits[0]["content"][:220]
                raw_answer = (
                    f"Segun '{hits[0]['documentTitle']}', te sugiero revisar: \"{snippet}...\". "
                    "¿Que parte de este concepto queres aplicar en tu enfoque?"
                )
            else:
                raw_answer = (
                    "Todavia no hay material indexado para este tema en el curso. "
                    "Revisa la consigna e indica que concepto te genera dudas."
                )

        anti_leak_applied = False
        if _CODE_SOLUTION_RE.search(raw_answer):
            anti_leak_applied = True
            raw_answer = (
                "No puedo compartir una solucion completa ni codigo resuelto. "
                "Revisa el concepto clave del material citado y contame que estrategia pensaste."
            )

        citations = [
            {
                "documentId": h["documentId"],
                "documentTitle": h["documentTitle"],
                "chunkIndex": h["chunkIndex"],
                "score": h["score"],
            }
            for h in hits
        ]
        return {
            "answer": raw_answer,
            "citations": citations,
            "modelUsed": model_used,
            "antiLeakApplied": anti_leak_applied,
        }

    @staticmethod
    def _serialize_doc(doc: CourseRagDocument, chunk_count: int) -> dict:
        return {
            "id": str(doc.id),
            "courseId": str(doc.course_id),
            "title": doc.title,
            "sourceType": doc.source_type,
            "chunkCount": chunk_count,
            "active": doc.active,
            "createdAt": doc.created_at.isoformat(),
        }
