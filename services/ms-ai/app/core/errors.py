from datetime import datetime, timezone
from fastapi import FastAPI, Request
from fastapi.exceptions import RequestValidationError
from fastapi.responses import JSONResponse

from app.core.logging import correlation_id_ctx


class DomainError(Exception):
    def __init__(
        self,
        status_code: int,
        error_code: str,
        message: str,
        headers: dict[str, str] | None = None,
    ) -> None:
        super().__init__(message)
        self.status_code = status_code
        self.error_code = error_code
        self.message = message
        self.headers = headers or {}


def error_payload(status_code: int, error_code: str, message: str, correlation_id: str | None = None) -> dict:
    return {
        "status": status_code,
        "error": error_code,
        "message": message,
        "correlationId": correlation_id or correlation_id_ctx.get() or "",
        "timestamp": datetime.now(timezone.utc).isoformat(),
    }


def register_exception_handlers(app: FastAPI) -> None:
    @app.exception_handler(DomainError)
    async def domain_error_handler(request: Request, exc: DomainError) -> JSONResponse:
        cid = request.headers.get("X-Correlation-Id") or correlation_id_ctx.get() or ""
        headers = {"X-Correlation-Id": cid, **exc.headers} if cid else exc.headers
        return JSONResponse(
            status_code=exc.status_code,
            content=error_payload(exc.status_code, exc.error_code, exc.message, cid),
            headers=headers,
        )

    @app.exception_handler(RequestValidationError)
    async def validation_error_handler(request: Request, exc: RequestValidationError) -> JSONResponse:
        cid = request.headers.get("X-Correlation-Id") or correlation_id_ctx.get() or ""
        details = "; ".join(
            f"{'.'.join(str(p) for p in err.get('loc', []))}: {err.get('msg', '')}"
            for err in exc.errors()
        )
        headers = {"X-Correlation-Id": cid} if cid else {}
        return JSONResponse(
            status_code=400,
            content=error_payload(400, "VALIDATION_ERROR", details or "Solicitud invalida", cid),
            headers=headers,
        )

    @app.exception_handler(Exception)
    async def unhandled_error_handler(request: Request, exc: Exception) -> JSONResponse:
        cid = request.headers.get("X-Correlation-Id") or correlation_id_ctx.get() or ""
        headers = {"X-Correlation-Id": cid} if cid else {}
        return JSONResponse(
            status_code=500,
            content=error_payload(500, "INTERNAL_SERVER_ERROR", "Error interno en ms-ai", cid),
            headers=headers,
        )
