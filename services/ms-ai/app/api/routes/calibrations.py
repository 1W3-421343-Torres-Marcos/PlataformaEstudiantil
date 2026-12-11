from uuid import UUID

from fastapi import APIRouter, Query, Request, status

from app.core.security import get_current_user
from app.domain.services.calibration_service import CalibrationService, GoldenSetCaseRequest

router = APIRouter(prefix="/api/v1/ai", tags=["Calibrations"])
_service = CalibrationService()


@router.get("/internal/courses/{course_id}/calibration-status")
async def internal_course_calibration_status(course_id: UUID, request: Request) -> dict:
    async with request.app.state.session_factory() as session:
        return await _service.get_course_calibration_status(session, course_id)


@router.get("/admin/golden-set/platform")
async def list_platform_golden_set(request: Request) -> dict:
    async with request.app.state.session_factory() as session:
        items = await _service.list_platform_cases(session)
    return {"items": items}


@router.post("/admin/golden-set/platform", status_code=status.HTTP_201_CREATED)
async def create_platform_golden_set_case(
    body: GoldenSetCaseRequest, request: Request
) -> dict:
    actor = get_current_user(request)
    async with request.app.state.session_factory() as session:
        return await _service.create_platform_case(session, body, actor)


@router.delete(
    "/admin/golden-set/platform/{case_id}", status_code=status.HTTP_204_NO_CONTENT
)
async def deactivate_platform_golden_set_case(case_id: UUID, request: Request) -> None:
    actor = get_current_user(request)
    async with request.app.state.session_factory() as session:
        await _service.deactivate_platform_case(session, case_id, actor)


@router.post("/admin/calibrations/platform")
async def run_platform_calibration(request: Request) -> dict:
    actor = get_current_user(request)
    async with request.app.state.session_factory() as session:
        return await _service.run_platform_calibration(
            session,
            actor,
            redis_client=request.app.state.redis_client,
            llm_gateway=request.app.state.llm_gateway,
        )


@router.get("/admin/calibrations/platform")
async def get_latest_platform_calibration(request: Request) -> dict:
    async with request.app.state.session_factory() as session:
        latest = await _service.get_latest_platform_calibration(session)
    return {"calibration": latest}


@router.get("/courses/{course_id}/golden-set")
async def list_course_golden_set(course_id: UUID, request: Request) -> dict:
    actor = get_current_user(request)
    async with request.app.state.session_factory() as session:
        items = await _service.list_course_cases(session, course_id, actor)
    return {"items": items}


@router.post("/courses/{course_id}/golden-set", status_code=status.HTTP_201_CREATED)
async def create_course_golden_set_case(
    course_id: UUID, body: GoldenSetCaseRequest, request: Request
) -> dict:
    actor = get_current_user(request)
    async with request.app.state.session_factory() as session:
        return await _service.create_course_case(session, course_id, body, actor)


@router.delete(
    "/courses/{course_id}/golden-set/{case_id}", status_code=status.HTTP_204_NO_CONTENT
)
async def deactivate_course_golden_set_case(
    course_id: UUID, case_id: UUID, request: Request
) -> None:
    actor = get_current_user(request)
    async with request.app.state.session_factory() as session:
        await _service.deactivate_course_case(session, course_id, case_id, actor)


@router.post("/courses/{course_id}/calibrate")
async def run_course_calibration(course_id: UUID, request: Request) -> dict:
    actor = get_current_user(request)
    async with request.app.state.session_factory() as session:
        return await _service.run_course_calibration(
            session,
            course_id,
            actor,
            redis_client=request.app.state.redis_client,
            llm_gateway=request.app.state.llm_gateway,
            event_publisher=getattr(request.app.state, "event_publisher", None),
        )


@router.get("/courses/{course_id}/calibration")
async def get_course_calibration(course_id: UUID, request: Request) -> dict:
    async with request.app.state.session_factory() as session:
        status_view = await _service.get_course_calibration_status(session, course_id)
        latest = await _service.get_latest_course_calibration(session, course_id)
    return {"status": status_view, "latestCalibration": latest}


@router.get("/courses/{course_id}/calibration-alert")
async def get_course_calibration_alert(course_id: UUID, request: Request) -> dict:
    actor = get_current_user(request)
    async with request.app.state.session_factory() as session:
        alert = await _service.get_course_alert(session, course_id, actor)
    return {"alert": alert}


@router.get("/alerts/uncalibrated-courses")
async def list_uncalibrated_course_alerts(
    request: Request,
    window_days: int = Query(default=7, ge=1, le=60, alias="windowDays"),
) -> dict:
    get_current_user(request)
    async with request.app.state.session_factory() as session:
        items = await _service.check_uncalibrated_course_alerts(
            session,
            window_days=window_days,
            event_publisher=getattr(request.app.state, "event_publisher", None),
        )
    return {"items": items}
