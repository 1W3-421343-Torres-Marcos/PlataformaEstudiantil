import json
import logging
from typing import Any
from uuid import UUID

from redis.asyncio import Redis

from app.core.errors import DomainError

logger = logging.getLogger(__name__)

CACHE_KEY_PREFIX = "codepath:config:par:"
CACHE_KEY_ALL = "codepath:config:par:all"

DEFAULT_PAR_VALUES: dict[str, Any] = {
    "PAR-05": 20,
    "PAR-10": 10,
    "PAR-11": 70,
    "PAR-14": {"avgTolerance": 5, "dimTolerance": 10},
    "PAR-15": "MONTHLY_AND_ON_MODEL_VERSION_CHANGE",
}


class RedisParameterAndRateLimitClient:
    def __init__(
        self,
        redis: Redis,
        per_minute_limit: int = 20,
        per_day_limit: int = 200,
    ) -> None:
        self._redis = redis
        self._per_minute_limit = per_minute_limit
        self._per_day_limit = per_day_limit

    async def ping(self) -> bool:
        try:
            return bool(await self._redis.ping())
        except Exception as exc:  # noqa: BLE001
            logger.warning("Redis ping failed: %s", exc)
            return False

    async def get_parameter_value(self, code: str) -> Any:
        norm_code = code.strip().upper()
        try:
            raw_single = await self._redis.get(f"{CACHE_KEY_PREFIX}{norm_code}")
            if raw_single:
                return self._unwrap_value(json.loads(raw_single))

            raw_all = await self._redis.get(CACHE_KEY_ALL)
            if raw_all:
                items = json.loads(raw_all)
                if isinstance(items, list):
                    for item in items:
                        if isinstance(item, dict) and str(item.get("code", "")).upper() == norm_code:
                            return self._unwrap_value(item)
        except Exception as exc:  # noqa: BLE001
            logger.warning("Error reading %s from Redis; falling back to PRD default: %s", norm_code, exc)

        return DEFAULT_PAR_VALUES.get(norm_code)

    async def put_parameter_value(self, code: str, raw_value: Any) -> None:
        norm_code = code.strip().upper()
        parsed = json.loads(raw_value) if isinstance(raw_value, str) else raw_value
        payload = json.dumps({"code": norm_code, "value": parsed})
        await self._redis.set(f"{CACHE_KEY_PREFIX}{norm_code}", payload, ex=1800)

    async def get_par11_anti_leak_threshold(self) -> float:
        val = await self.get_parameter_value("PAR-11")
        try:
            return max(1.0, min(100.0, float(val)))
        except (TypeError, ValueError):
            return 70.0

    async def get_par05_modifier_percent(self) -> float:
        val = await self.get_parameter_value("PAR-05")
        try:
            return max(0.0, min(100.0, float(val)))
        except (TypeError, ValueError):
            return 20.0

    async def get_par10_audit_sample_percent(self) -> int:
        val = await self.get_parameter_value("PAR-10")
        try:
            return max(1, min(100, int(round(float(val)))))
        except (TypeError, ValueError):
            return 10

    async def get_par14_tolerances(self) -> tuple[float, float]:
        val = await self.get_parameter_value("PAR-14")
        if isinstance(val, dict):
            try:
                avg_tol = float(val.get("avgTolerance", 5))
                dim_tol = float(val.get("dimTolerance", 10))
                return avg_tol, dim_tol
            except (TypeError, ValueError):
                pass
        return 5.0, 10.0

    async def check_rate_limit(self, user_id: UUID, scope: str = "tutor") -> dict[str, int]:
        min_key = f"codepath:ai:rl:{scope}:min:{user_id}"
        day_key = f"codepath:ai:rl:{scope}:day:{user_id}"

        min_count = int(await self._redis.incr(min_key))
        if min_count == 1:
            await self._redis.expire(min_key, 60)
        if min_count > self._per_minute_limit:
            raise DomainError(
                429,
                "AI_RATE_LIMIT_EXCEEDED",
                "Limite de consultas por minuto al tutor de IA superado.",
                headers={"Retry-After": "60"},
            )

        day_count = int(await self._redis.incr(day_key))
        if day_count == 1:
            await self._redis.expire(day_key, 86400)
        if day_count > self._per_day_limit:
            raise DomainError(
                429,
                "AI_RATE_LIMIT_EXCEEDED",
                "Limite diario de consultas al tutor de IA superado.",
                headers={"Retry-After": "3600"},
            )

        return {
            "minuteRemaining": max(0, self._per_minute_limit - min_count),
            "dayRemaining": max(0, self._per_day_limit - day_count),
        }

    @staticmethod
    def _unwrap_value(payload: Any) -> Any:
        if isinstance(payload, dict) and "value" in payload:
            return payload["value"]
        return payload
