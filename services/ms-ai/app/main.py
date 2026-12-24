from contextlib import asynccontextmanager

from fastapi import FastAPI
from motor.motor_asyncio import AsyncIOMotorClient
from redis.asyncio import Redis

from app.api.routes.admin_models import router as admin_models_router
from app.api.routes.appeals import router as appeals_router
from app.api.routes.audit_samples import router as audit_samples_router
from app.api.routes.calibrations import router as calibrations_router
from app.api.routes.drift import router as drift_router
from app.api.routes.evaluations import router as evaluations_router
from app.api.routes.generator import router as generator_router
from app.api.routes.health import router as health_router
from app.api.routes.moderation import router as moderation_router
from app.api.routes.rag import router as rag_router
from app.api.routes.transcripts_and_refs import router as transcripts_refs_router
from app.api.routes.tutor import router as tutor_router
from app.core.config import Settings, get_settings
from app.core.errors import register_exception_handlers
from app.core.logging import configure_logging
from app.core.security import GatewayAuthMiddleware
from app.domain.services.calibration_service import CalibrationService
from app.domain.services.evaluator_service import EvaluatorService
from app.domain.services.model_config_service import ModelConfigService
from app.infrastructure.database import create_engine_and_sessionmaker
from app.infrastructure.llm_gateway import LlmGateway
from app.infrastructure.mongo_transcripts import MongoTranscriptRepository
from app.infrastructure.rabbitmq_consumer import RabbitMqEventConsumer
from app.infrastructure.rabbitmq_publisher import RabbitMqEventPublisher
from app.infrastructure.redis_client import RedisParameterAndRateLimitClient


def create_app(
    settings: Settings | None = None,
    *,
    session_factory=None,
    engine=None,
    redis_client: RedisParameterAndRateLimitClient | None = None,
    transcript_repo: MongoTranscriptRepository | None = None,
    llm_gateway: LlmGateway | None = None,
    event_publisher: RabbitMqEventPublisher | None = None,
    skip_startup_infra: bool = False,
) -> FastAPI:
    cfg = settings or get_settings()
    configure_logging()

    @asynccontextmanager
    async def lifespan(application: FastAPI):
        own_engine = None
        own_redis = None
        own_mongo = None
        own_publisher = None

        if session_factory is None:
            own_engine, sf = create_engine_and_sessionmaker(cfg.postgres_async_url)
            application.state.session_factory = sf
            application.state.engine = own_engine
        else:
            application.state.session_factory = session_factory
            application.state.engine = engine

        if redis_client is None:
            own_redis = Redis.from_url(cfg.redis_url, decode_responses=True)
            application.state.redis_client = RedisParameterAndRateLimitClient(
                own_redis,
                per_minute_limit=cfg.ai_tutor_rate_limit_per_min,
                per_day_limit=cfg.ai_tutor_rate_limit_per_day,
            )
        else:
            application.state.redis_client = redis_client

        if transcript_repo is None:
            own_mongo = AsyncIOMotorClient(cfg.mongo_uri)
            repo = MongoTranscriptRepository(own_mongo[cfg.ai_mongo_db])
            application.state.transcript_repo = repo
        else:
            application.state.transcript_repo = transcript_repo

        application.state.llm_gateway = llm_gateway or LlmGateway(cfg)
        if event_publisher is None:
            own_publisher = RabbitMqEventPublisher(cfg.rabbitmq_url)
            application.state.event_publisher = own_publisher
        else:
            application.state.event_publisher = event_publisher

        if not skip_startup_infra:
            async with application.state.session_factory() as session:
                await ModelConfigService().ensure_default_assignments(session)
                await EvaluatorService().ensure_default_rubric(session)
                await CalibrationService().ensure_default_platform_golden_set(session)
            await application.state.transcript_repo.ensure_indexes()
            if own_publisher is not None:
                await own_publisher.connect()
            consumer = RabbitMqEventConsumer(
                rabbitmq_url=cfg.rabbitmq_url,
                session_factory=application.state.session_factory,
                redis_client=application.state.redis_client,
                transcript_repo=application.state.transcript_repo,
                llm_gateway=application.state.llm_gateway,
                event_publisher=application.state.event_publisher,
            )
            application.state.event_consumer = consumer
            await consumer.start()

        try:
            yield
        finally:
            consumer_ref = getattr(application.state, "event_consumer", None)
            if consumer_ref is not None:
                await consumer_ref.stop()
            if own_publisher is not None:
                await own_publisher.close()
            if own_redis is not None:
                await own_redis.aclose()
            if own_mongo is not None:
                own_mongo.close()
            if own_engine is not None:
                await own_engine.dispose()

    app = FastAPI(
        title="CodePath ms-ai",
        version="0.1.0",
        lifespan=lifespan,
    )
    app.state.settings = cfg
    if session_factory is not None:
        app.state.session_factory = session_factory
    if engine is not None:
        app.state.engine = engine
    if redis_client is not None:
        app.state.redis_client = redis_client
    if transcript_repo is not None:
        app.state.transcript_repo = transcript_repo
    if llm_gateway is not None:
        app.state.llm_gateway = llm_gateway
    if event_publisher is not None:
        app.state.event_publisher = event_publisher
    app.add_middleware(GatewayAuthMiddleware, gateway_internal_secret=cfg.gateway_internal_secret)
    register_exception_handlers(app)

    app.include_router(health_router)
    app.include_router(admin_models_router)
    app.include_router(transcripts_refs_router)
    app.include_router(tutor_router)
    app.include_router(evaluations_router)
    app.include_router(calibrations_router)
    app.include_router(appeals_router)
    app.include_router(audit_samples_router)
    app.include_router(moderation_router)
    app.include_router(rag_router)
    app.include_router(generator_router)
    app.include_router(drift_router)
    return app


app = create_app()
