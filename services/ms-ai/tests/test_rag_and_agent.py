from uuid import uuid4

import pytest

from app.infrastructure.llm_gateway import LlmGateway
from tests.conftest import PROF_USER_ID, STUDENT_A_ID, TEST_GATEWAY_SECRET, auth_headers


@pytest.mark.asyncio
async def test_rag_ingest_course_isolation_citations_and_anti_leak(test_env):
    client = test_env["client"]
    course_a = test_env["course_id"]
    course_b = str(uuid4())

    # 1. Student cannot ingest documents (403)
    denied = await client.post(
        f"/api/v1/ai/courses/{course_a}/rag/documents",
        headers=auth_headers(STUDENT_A_ID, "ALUMNO"),
        json={
            "title": "Apunte no autorizado",
            "sourceType": "NOTES",
            "content": "Contenido que un alumno no deberia poder indexar.",
        },
    )
    assert denied.status_code == 403

    # 2. Professor ingests document in course A
    ing = await client.post(
        f"/api/v1/ai/courses/{course_a}/rag/documents",
        headers=auth_headers(PROF_USER_ID, "PROFESOR"),
        json={
            "title": "Guia de Grafos y Dijkstra",
            "sourceType": "GUIDE",
            "content": (
                "El algoritmo de Dijkstra calcula caminos minimos desde un nodo origen "
                "cuando todos los pesos de las aristas son no negativos. Utiliza una cola "
                "de prioridad para extraer siempre la distancia minima tentativa."
            ),
        },
    )
    assert ing.status_code == 200
    doc_id = ing.json()["id"]
    assert ing.json()["chunkCount"] >= 1

    # 3. Internal RAG ask in course A cites the guide
    ask_a = await client.post(
        "/api/v1/ai/internal/rag/ask",
        headers={"X-Gateway-Secret": TEST_GATEWAY_SECRET},
        json={"courseId": course_a, "question": "¿Como funciona Dijkstra y la cola de prioridad?"},
    )
    assert ask_a.status_code == 200
    body_a = ask_a.json()
    assert len(body_a["citations"]) == 1
    assert body_a["citations"][0]["documentTitle"] == "Guia de Grafos y Dijkstra"

    # 4. Strict course isolation: course B gets zero citations from course A
    ask_b = await client.post(
        "/api/v1/ai/internal/rag/ask",
        headers={"X-Gateway-Secret": TEST_GATEWAY_SECRET},
        json={"courseId": course_b, "question": "Dijkstra"},
    )
    assert ask_b.status_code == 200
    assert ask_b.json()["citations"] == []

    # 5. Anti-leak guardrail blocks direct code solutions from LLM
    async def leaking_completion(**kwargs):
        return "def dijkstra(graph, start):\n    dist = {node: float('inf') for node in graph}\n    dist[start] = 0\n    return dist"

    test_env["app"].state.llm_gateway = LlmGateway(
        test_env["settings"], completion_fn=leaking_completion
    )
    leak_resp = await client.post(
        "/api/v1/ai/internal/rag/ask",
        headers={"X-Gateway-Secret": TEST_GATEWAY_SECRET},
        json={"courseId": course_a, "question": "Explicame Dijkstra"},
    )
    assert leak_resp.status_code == 200
    assert leak_resp.json()["antiLeakApplied"] is True
    assert "def dijkstra" not in leak_resp.json()["answer"]

    # 6. Soft delete removes document from future retrieval
    deleted = await client.delete(
        f"/api/v1/ai/courses/{course_a}/rag/documents/{doc_id}",
        headers=auth_headers(PROF_USER_ID, "PROFESOR"),
    )
    assert deleted.status_code == 200
    assert deleted.json()["active"] is False

    listed = await client.get(
        f"/api/v1/ai/courses/{course_a}/rag/documents",
        headers=auth_headers(PROF_USER_ID, "PROFESOR"),
    )
    assert listed.json()["items"] == []
