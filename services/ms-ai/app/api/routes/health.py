from fastapi import APIRouter, Request
from sqlalchemy import text

router = APIRouter(tags=["Health"])


@router.get("/health")
@router.get("/api/v1/ai/health")
async def health(request: Request) -> dict:
    pg_ok = False
    try:
        async with request.app.state.session_factory() as session:
            await session.execute(text("SELECT 1"))
            pg_ok = True
    except Exception:  # noqa: BLE001
        pg_ok = False

    mongo_ok = await request.app.state.transcript_repo.ping()
    redis_ok = await request.app.state.redis_client.ping()

    return {
        "status": "UP" if (pg_ok and mongo_ok and redis_ok) else "DEGRADED",
        "service": "ms-ai",
        "components": {
            "postgres": "UP" if pg_ok else "DOWN",
            "mongodb": "UP" if mongo_ok else "DOWN",
            "redis": "UP" if redis_ok else "DOWN",
        },
    }
