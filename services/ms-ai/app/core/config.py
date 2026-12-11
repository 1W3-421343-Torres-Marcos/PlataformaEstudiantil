from functools import lru_cache
from urllib.parse import quote_plus

from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    model_config = SettingsConfigDict(env_file=".env", extra="ignore")

    service_name: str = "ms-ai"
    ai_port: int = 8084

    postgres_host: str = "localhost"
    postgres_port: int = 5432
    ai_db_name: str = "db_ai"
    ai_db_user: str = "ai_user"
    ai_db_password: str = "change_me_ai_db"

    mongo_host: str = "localhost"
    mongo_port: int = 27017
    ai_mongo_db: str = "ai_transcripts"
    ai_mongo_user: str = "ai_mongo_user"
    ai_mongo_password: str = "change_me_ai_mongo"

    redis_host: str = "localhost"
    redis_port: int = 6379
    redis_password: str = ""

    rabbitmq_host: str = "localhost"
    rabbitmq_port: int = 5672
    rabbitmq_default_user: str = "codepath_mq"
    rabbitmq_default_pass: str = "change_me_rabbitmq"

    gateway_internal_secret: str = "dev_gateway_internal_secret"

    llm_mock_mode: bool = True
    llm_api_key: str = ""
    llm_timeout_seconds: float = 15.0

    ai_tutor_rate_limit_per_min: int = 20
    ai_tutor_rate_limit_per_day: int = 200

    @property
    def postgres_async_url(self) -> str:
        user = quote_plus(self.ai_db_user)
        pwd = quote_plus(self.ai_db_password)
        return (
            f"postgresql+asyncpg://{user}:{pwd}"
            f"@{self.postgres_host}:{self.postgres_port}/{self.ai_db_name}"
        )

    @property
    def mongo_uri(self) -> str:
        user = quote_plus(self.ai_mongo_user)
        pwd = quote_plus(self.ai_mongo_password)
        return (
            f"mongodb://{user}:{pwd}"
            f"@{self.mongo_host}:{self.mongo_port}/{self.ai_mongo_db}?authSource={self.ai_mongo_db}"
        )

    @property
    def redis_url(self) -> str:
        if self.redis_password:
            pwd = quote_plus(self.redis_password)
            return f"redis://:{pwd}@{self.redis_host}:{self.redis_port}/0"
        return f"redis://{self.redis_host}:{self.redis_port}/0"

    @property
    def rabbitmq_url(self) -> str:
        user = quote_plus(self.rabbitmq_default_user)
        pwd = quote_plus(self.rabbitmq_default_pass)
        return f"amqp://{user}:{pwd}@{self.rabbitmq_host}:{self.rabbitmq_port}/"


@lru_cache(maxsize=1)
def get_settings() -> Settings:
    return Settings()
