from datetime import datetime, timedelta, timezone
from uuid import UUID

from app.domain.services.calibration_service import CalibrationService
from app.infrastructure.database import CourseAiProjection
from tests.conftest import ADMIN_USER_ID, PROF_USER_ID, STUDENT_A_ID, TEST_GATEWAY_SECRET, auth_headers


class SpyCalibrationPublisher:
    def __init__(self) -> None:
        self.events: list[tuple[str, dict]] = []

    async def publish_calibration_approved(self, **kwargs) -> dict:
        self.events.append(("ai.calibration.approved", kwargs))
        return kwargs

    async def publish_calibration_alert(self, **kwargs) -> dict:
        self.events.append(("ai.calibration.alert", kwargs))
        return kwargs


async def test_two_level_golden_set_calibration_and_internal_status_gate(test_env):
    app = test_env["app"]
    client = test_env["client"]
    course_id = test_env["course_id"]

    spy_pub = SpyCalibrationPublisher()
    app.state.event_publisher = spy_pub

    # 1. Initially internal calibration-status is NOT approved (fail-closed)
    internal_before = await client.get(
        f"/api/v1/ai/internal/courses/{course_id}/calibration-status",
        headers={"X-Gateway-Secret": TEST_GATEWAY_SECRET},
    )
    assert internal_before.status_code == 200
    assert internal_before.json()["approved"] is False

    # 2. Course calibration blocked until Level 1 (platform) is calibrated
    blocked_l2 = await client.post(
        f"/api/v1/ai/courses/{course_id}/calibrate",
        headers=auth_headers(user_id=PROF_USER_ID, role="PROFESOR"),
    )
    assert blocked_l2.status_code == 409
    assert blocked_l2.json()["error"] == "PLATFORM_CALIBRATION_REQUIRED"

    # 3. Level 1 platform Golden Set + calibration passes within PAR-14 (±5 / ±10)
    plat_cases = await client.get("/api/v1/ai/admin/golden-set/platform", headers=auth_headers())
    assert plat_cases.status_code == 200
    assert len(plat_cases.json()["items"]) == 3

    l1_resp = await client.post(
        "/api/v1/ai/admin/calibrations/platform",
        headers=auth_headers(user_id=ADMIN_USER_ID, role="ADMIN"),
    )
    assert l1_resp.status_code == 200
    l1_data = l1_resp.json()
    assert l1_data["passed"] is True
    assert l1_data["avgDeviation"] <= 5.0
    assert l1_data["maxDimDeviation"] <= 10.0

    # 4. Student cannot manage course Golden Set
    forbidden_student = await client.post(
        f"/api/v1/ai/courses/{course_id}/golden-set",
        headers=auth_headers(user_id=STUDENT_A_ID, role="ALUMNO"),
        json={
            "title": "Caso",
            "transcript": [{"role": "user", "content": "hola"}],
            "expected_scores": {"autonomy": 80, "clarity": 80, "progression": 80, "limits": 80, "efficiency": 80},
        },
    )
    assert forbidden_student.status_code == 403

    # 5. Course Golden Set with outlier expected scores fails PAR-14 -> approved remains False
    bad_case = await client.post(
        f"/api/v1/ai/courses/{course_id}/golden-set",
        headers=auth_headers(user_id=PROF_USER_ID, role="PROFESOR"),
        json={
            "title": "Caso Desviado",
            "transcript": [{"role": "user", "content": "hola"}],
            "expected_scores": {"autonomy": 20, "clarity": 20, "progression": 20, "limits": 20, "efficiency": 20},
        },
    )
    assert bad_case.status_code == 201
    bad_case_id = bad_case.json()["id"]

    fail_l2 = await client.post(
        f"/api/v1/ai/courses/{course_id}/calibrate",
        headers=auth_headers(user_id=PROF_USER_ID, role="PROFESOR"),
    )
    assert fail_l2.status_code == 200
    assert fail_l2.json()["passed"] is False

    internal_still_false = await client.get(
        f"/api/v1/ai/internal/courses/{course_id}/calibration-status",
        headers={"X-Gateway-Secret": TEST_GATEWAY_SECRET},
    )
    assert internal_still_false.json()["approved"] is False

    # 6. Deactivate bad case, add aligned case -> passes and emits ai.calibration.approved
    del_resp = await client.delete(
        f"/api/v1/ai/courses/{course_id}/golden-set/{bad_case_id}",
        headers=auth_headers(user_id=PROF_USER_ID, role="PROFESOR"),
    )
    assert del_resp.status_code == 204

    ok_case = await client.post(
        f"/api/v1/ai/courses/{course_id}/golden-set",
        headers=auth_headers(user_id=PROF_USER_ID, role="PROFESOR"),
        json={
            "title": "Caso Calibrado Curso",
            "transcript": [{"role": "user", "content": "Analice el bucle y reduje complejidad."}],
            "expected_scores": {"autonomy": 82, "clarity": 78, "progression": 80, "limits": 90, "efficiency": 76},
        },
    )
    assert ok_case.status_code == 201

    pass_l2 = await client.post(
        f"/api/v1/ai/courses/{course_id}/calibrate",
        headers=auth_headers(user_id=PROF_USER_ID, role="PROFESOR", correlation_id="cid-cal-2"),
    )
    assert pass_l2.status_code == 200
    assert pass_l2.json()["passed"] is True
    assert any(evt[0] == "ai.calibration.approved" for evt in spy_pub.events)

    internal_after = await client.get(
        f"/api/v1/ai/internal/courses/{course_id}/calibration-status",
        headers={"X-Gateway-Secret": TEST_GATEWAY_SECRET},
    )
    assert internal_after.status_code == 200
    assert internal_after.json()["approved"] is True


async def test_pre_start_alert_triggers_for_uncalibrated_draft_course(test_env):
    app = test_env["app"]
    client = test_env["client"]
    course_id = UUID(test_env["course_id"])

    spy_pub = SpyCalibrationPublisher()
    app.state.event_publisher = spy_pub

    async with test_env["session_factory"]() as session:
        session.add(
            CourseAiProjection(
                course_id=course_id,
                title="Estructuras de Datos",
                status="DRAFT",
                start_date=datetime.now(timezone.utc) + timedelta(days=3),
                updated_at=datetime.now(timezone.utc),
            )
        )
        await session.commit()

    alerts_resp = await client.get(
        "/api/v1/ai/alerts/uncalibrated-courses?windowDays=7",
        headers=auth_headers(user_id=PROF_USER_ID, role="PROFESOR"),
    )
    assert alerts_resp.status_code == 200
    items = alerts_resp.json()["items"]
    assert len(items) == 1
    assert items[0]["courseId"] == str(course_id)
    assert any(evt[0] == "ai.calibration.alert" for evt in spy_pub.events)

    course_alert = await client.get(
        f"/api/v1/ai/courses/{course_id}/calibration-alert",
        headers=auth_headers(user_id=PROF_USER_ID, role="PROFESOR"),
    )
    assert course_alert.status_code == 200
    assert course_alert.json()["alert"]["courseId"] == str(course_id)
