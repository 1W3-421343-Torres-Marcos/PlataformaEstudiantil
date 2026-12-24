import fnmatch
from copy import deepcopy
from uuid import uuid4

import httpx
import pytest
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker, create_async_engine

from app.core.config import Settings
from app.domain.services.model_config_service import ModelConfigService
from app.infrastructure.database import Base
from app.infrastructure.llm_gateway import LlmGateway
from app.infrastructure.mongo_transcripts import MongoTranscriptRepository
from app.infrastructure.redis_client import RedisParameterAndRateLimitClient
from app.main import create_app

TEST_GATEWAY_SECRET = "test_gateway_secret_f31"
ADMIN_USER_ID = "11111111-1111-1111-1111-111111111111"
PROF_USER_ID = "22222222-2222-2222-2222-222222222222"
STUDENT_A_ID = "33333333-3333-3333-3333-333333333333"
STUDENT_B_ID = "44444444-4444-4444-4444-444444444444"


class FakeRedis:
    def __init__(self) -> None:
        self.store: dict[str, str] = {}
        self.ttls: dict[str, int] = {}

    async def ping(self) -> bool:
        return True

    async def get(self, key: str) -> str | None:
        return self.store.get(key)

    async def set(self, key: str, value: str, ex: int | None = None) -> bool:
        self.store[key] = value
        if ex is not None:
            self.ttls[key] = ex
        return True

    async def incr(self, key: str) -> int:
        current = int(self.store.get(key, "0")) + 1
        self.store[key] = str(current)
        return current

    async def expire(self, key: str, seconds: int) -> bool:
        self.ttls[key] = seconds
        return True

    async def scan_iter(self, match: str = "*"):
        for key in list(self.store.keys()):
            if fnmatch.fnmatch(key, match):
                yield key


class FakeCursor:
    def __init__(self, docs: list[dict]) -> None:
        self._docs = docs

    def sort(self, field: str, direction: int) -> "FakeCursor":
        reverse = direction < 0
        self._docs.sort(key=lambda d: str(d.get(field, "")), reverse=reverse)
        return self

    def limit(self, count: int) -> "FakeCursor":
        self._docs = self._docs[:count]
        return self

    async def to_list(self, length: int | None = None) -> list[dict]:
        return deepcopy(self._docs[:length] if length is not None else self._docs)


class FakeCollection:
    def __init__(self) -> None:
        self.docs: list[dict] = []
        self.indexes: list = []

    async def create_index(self, keys, **kwargs) -> str:
        self.indexes.append((keys, kwargs))
        return "idx"

    async def find_one(self, query: dict, projection: dict | None = None) -> dict | None:
        for doc in self.docs:
            if self._matches(doc, query):
                return deepcopy(doc)
        return None

    def find(self, query: dict, projection: dict | None = None) -> FakeCursor:
        matched = [deepcopy(doc) for doc in self.docs if self._matches(doc, query)]
        return FakeCursor(matched)

    async def update_one(self, query: dict, update: dict, upsert: bool = False) -> None:
        target = None
        for doc in self.docs:
            if self._matches(doc, query):
                target = doc
                break
        if target is None:
            if not upsert:
                return
            target = {}
            for k, v in update.get("$setOnInsert", {}).items():
                target[k] = deepcopy(v)
            self.docs.append(target)

        for k, v in update.get("$set", {}).items():
            target[k] = deepcopy(v)

        for k, v in update.get("$push", {}).items():
            arr = target.setdefault(k, [])
            if isinstance(v, dict) and "$each" in v:
                arr.extend(deepcopy(v["$each"]))
            else:
                arr.append(deepcopy(v))

    async def update_many(self, query: dict, update: dict) -> object:
        modified = 0
        for doc in self.docs:
            if self._matches(doc, query):
                for k, v in update.get("$set", {}).items():
                    doc[k] = deepcopy(v)
                modified += 1
        return type("UpdateResult", (), {"modified_count": modified})()

    @staticmethod
    def _matches(doc: dict, query: dict) -> bool:
        return all(doc.get(k) == v for k, v in query.items())


class FakeMongoDb:
    def __init__(self) -> None:
        self._collections: dict[str, FakeCollection] = {}

    def __getitem__(self, name: str) -> FakeCollection:
        if name not in self._collections:
            self._collections[name] = FakeCollection()
        return self._collections[name]

    async def command(self, cmd: str) -> dict:
        return {"ok": 1}


def auth_headers(
    user_id: str = ADMIN_USER_ID,
    role: str = "ADMIN",
    correlation_id: str | None = None,
) -> dict[str, str]:
    headers = {
        "X-Gateway-Secret": TEST_GATEWAY_SECRET,
        "X-User-Id": user_id,
        "X-User-Role": role,
    }
    if correlation_id:
        headers["X-Correlation-Id"] = correlation_id
    return headers


@pytest.fixture
async def test_env():
    engine = create_async_engine("sqlite+aiosqlite:///:memory:")
    async with engine.begin() as conn:
        await conn.run_sync(Base.metadata.create_all)

    session_factory = async_sessionmaker(engine, expire_on_commit=False, class_=AsyncSession)
    async with session_factory() as session:
        await ModelConfigService().ensure_default_assignments(session)

    fake_redis = FakeRedis()
    redis_client = RedisParameterAndRateLimitClient(
        fake_redis,
        per_minute_limit=3,
        per_day_limit=10,
    )
    fake_mongo = FakeMongoDb()
    transcript_repo = MongoTranscriptRepository(fake_mongo)  # type: ignore[arg-type]
    await transcript_repo.ensure_indexes()

    settings = Settings(
        gateway_internal_secret=TEST_GATEWAY_SECRET,
        llm_mock_mode=True,
        ai_tutor_rate_limit_per_min=3,
        ai_tutor_rate_limit_per_day=10,
    )
    llm_gateway = LlmGateway(settings)

    app = create_app(
        settings=settings,
        session_factory=session_factory,
        engine=engine,
        redis_client=redis_client,
        transcript_repo=transcript_repo,
        llm_gateway=llm_gateway,
        skip_startup_infra=True,
    )

    transport = httpx.ASGITransport(app=app)
    async with httpx.AsyncClient(transport=transport, base_url="http://test") as client:
        yield {
            "app": app,
            "client": client,
            "session_factory": session_factory,
            "fake_redis": fake_redis,
            "redis_client": redis_client,
            "transcript_repo": transcript_repo,
            "settings": settings,
            "course_id": str(uuid4()),
            "challenge_id": str(uuid4()),
        }

    await engine.dispose()
