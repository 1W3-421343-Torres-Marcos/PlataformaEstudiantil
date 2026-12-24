from typing import Literal
from uuid import UUID

from fastapi import APIRouter, Request
from pydantic import BaseModel, Field

from app.core.security import get_current_user
from app.domain.services.rag_service import RagService

router = APIRouter(prefix="/api/v1/ai", tags=["RAG"])
_rag_service = RagService()


class IngestRagDocumentRequest(BaseModel):
    title: str = Field(min_length=2, max_length=200)
    sourceType: Literal["SYLLABUS", "SLIDES", "GUIDE", "NOTES"] = "NOTES"
    content: str = Field(min_length=10, max_length=50000)


class RagAskRequest(BaseModel):
    question: str = Field(min_length=2, max_length=2000)


class InternalRagAskRequest(BaseModel):
    courseId: UUID
    question: str = Field(min_length=2, max_length=2000)


@router.get("/courses/{course_id}/rag/documents")
async def list_rag_documents(request: Request, course_id: UUID) -> dict:
    async with request.app.state.session_factory() as session:
        items = await _rag_service.list_documents(session, course_id)
    return {"items": items}


@router.post("/courses/{course_id}/rag/documents")
async def ingest_rag_document(
    request: Request, course_id: UUID, body: IngestRagDocumentRequest
) -> dict:
    actor = get_current_user(request)
    async with request.app.state.session_factory() as session:
        return await _rag_service.ingest_document(
            session,
            course_id=course_id,
            title=body.title,
            source_type=body.sourceType,
            content=body.content,
            actor=actor,
        )


@router.delete("/courses/{course_id}/rag/documents/{document_id}")
async def delete_rag_document(
    request: Request, course_id: UUID, document_id: UUID
) -> dict:
    actor = get_current_user(request)
    async with request.app.state.session_factory() as session:
        return await _rag_service.soft_delete_document(session, course_id, document_id, actor)


@router.post("/courses/{course_id}/rag/ask")
async def ask_rag_course(request: Request, course_id: UUID, body: RagAskRequest) -> dict:
    async with request.app.state.session_factory() as session:
        return await _rag_service.ask(
            session,
            request.app.state.llm_gateway,
            course_id=course_id,
            question=body.question,
        )


@router.post("/internal/rag/ask")
async def ask_rag_internal(request: Request, body: InternalRagAskRequest) -> dict:
    async with request.app.state.session_factory() as session:
        return await _rag_service.ask(
            session,
            request.app.state.llm_gateway,
            course_id=body.courseId,
            question=body.question,
        )
