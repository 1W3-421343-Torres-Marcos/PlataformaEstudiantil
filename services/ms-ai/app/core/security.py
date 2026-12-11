import hmac
from dataclasses import dataclass
from enum import Enum
from uuid import UUID, uuid4

from fastapi import Request
from fastapi.responses import JSONResponse
from starlette.middleware.base import BaseHTTPMiddleware

from app.core.errors import error_payload
from app.core.logging import correlation_id_ctx

HEADER_USER_ID = "X-User-Id"
HEADER_USER_ROLE = "X-User-Role"
HEADER_USER_EMAIL = "X-User-Email"
HEADER_USER_LEGAJO = "X-User-Legajo"
HEADER_CORRELATION_ID = "X-Correlation-Id"
HEADER_GATEWAY_SECRET = "X-Gateway-Secret"


class Role(str, Enum):
    ADMIN = "ADMIN"
    PROFESOR = "PROFESOR"
    ALUMNO = "ALUMNO"


@dataclass(frozen=True)
class AuthenticatedUser:
    user_id: UUID
    role: Role
    email: str | None
    legajo: str | None
    correlation_id: str


class GatewayAuthMiddleware(BaseHTTPMiddleware):
    def __init__(self, app, gateway_internal_secret: str) -> None:
        super().__init__(app)
        if not gateway_internal_secret or not gateway_internal_secret.strip():
            raise ValueError("gateway_internal_secret cannot be empty")
        self._secret_bytes = gateway_internal_secret.encode("utf-8")

    async def dispatch(self, request: Request, call_next):
        incoming_cid = request.headers.get(HEADER_CORRELATION_ID, "").strip()
        correlation_id = incoming_cid if incoming_cid else str(uuid4())
        token = correlation_id_ctx.set(correlation_id)

        try:
            path = request.url.path
            if path in ("/health", "/api/v1/ai/health") or not path.startswith("/api/v1/ai/"):
                response = await call_next(request)
                response.headers[HEADER_CORRELATION_ID] = correlation_id
                return response

            provided_secret = request.headers.get(HEADER_GATEWAY_SECRET, "")
            if not provided_secret or not hmac.compare_digest(
                self._secret_bytes, provided_secret.encode("utf-8")
            ):
                return self._error_response(
                    401,
                    "GATEWAY_AUTH_REQUIRED",
                    "Acceso directo no autorizado fuera del API Gateway",
                    correlation_id,
                )

            if path.startswith("/api/v1/ai/internal/"):
                response = await call_next(request)
                response.headers[HEADER_CORRELATION_ID] = correlation_id
                return response

            raw_user_id = request.headers.get(HEADER_USER_ID, "").strip()
            raw_role = request.headers.get(HEADER_USER_ROLE, "").strip()
            if not raw_user_id or not raw_role:
                return self._error_response(
                    401,
                    "MISSING_IDENTITY_HEADERS",
                    "Faltan headers internos de identidad",
                    correlation_id,
                )

            try:
                user_id = UUID(raw_user_id)
                role = Role(raw_role.upper())
            except ValueError:
                return self._error_response(
                    401,
                    "INVALID_IDENTITY_HEADERS",
                    "Headers internos de identidad invalidos",
                    correlation_id,
                )

            if path.startswith("/api/v1/ai/admin") and role != Role.ADMIN:
                return self._error_response(
                    403,
                    "ADMIN_ROLE_REQUIRED",
                    "Operacion restringida exclusivamente al rol ADMIN",
                    correlation_id,
                )

            raw_email = request.headers.get(HEADER_USER_EMAIL)
            raw_legajo = request.headers.get(HEADER_USER_LEGAJO)
            request.state.authenticated_user = AuthenticatedUser(
                user_id=user_id,
                role=role,
                email=raw_email.strip() if raw_email and raw_email.strip() else None,
                legajo=raw_legajo.strip() if raw_legajo and raw_legajo.strip() else None,
                correlation_id=correlation_id,
            )
            response = await call_next(request)
            response.headers[HEADER_CORRELATION_ID] = correlation_id
            return response
        finally:
            correlation_id_ctx.reset(token)

    @staticmethod
    def _error_response(
        status_code: int, error_code: str, message: str, correlation_id: str
    ) -> JSONResponse:
        return JSONResponse(
            status_code=status_code,
            content=error_payload(status_code, error_code, message, correlation_id),
            headers={HEADER_CORRELATION_ID: correlation_id},
        )


def get_current_user(request: Request) -> AuthenticatedUser:
    user = getattr(request.state, "authenticated_user", None)
    if user is None:
        raise RuntimeError("AuthenticatedUser missing on request state")
    return user
