from tests.conftest import ADMIN_USER_ID, STUDENT_A_ID, TEST_GATEWAY_SECRET, auth_headers


async def test_health_is_public_and_propagates_correlation_id(test_env):
    client = test_env["client"]
    resp = await client.get("/api/v1/ai/health", headers={"X-Correlation-Id": "cid-health-1"})
    assert resp.status_code == 200
    assert resp.headers.get("X-Correlation-Id") == "cid-health-1"
    body = resp.json()
    assert body["status"] == "UP"
    assert body["service"] == "ms-ai"
    assert body["components"] == {"postgres": "UP", "mongodb": "UP", "redis": "UP"}


async def test_rejects_requests_without_gateway_secret(test_env):
    client = test_env["client"]
    resp = await client.get("/api/v1/ai/admin/models")
    assert resp.status_code == 401
    assert resp.json()["error"] == "GATEWAY_AUTH_REQUIRED"


async def test_rejects_missing_or_invalid_identity_headers(test_env):
    client = test_env["client"]
    resp = await client.get(
        "/api/v1/ai/admin/models",
        headers={"X-Gateway-Secret": TEST_GATEWAY_SECRET},
    )
    assert resp.status_code == 401
    assert resp.json()["error"] == "MISSING_IDENTITY_HEADERS"

    resp_bad = await client.get(
        "/api/v1/ai/admin/models",
        headers={
            "X-Gateway-Secret": TEST_GATEWAY_SECRET,
            "X-User-Id": "not-a-uuid",
            "X-User-Role": "ADMIN",
        },
    )
    assert resp_bad.status_code == 401
    assert resp_bad.json()["error"] == "INVALID_IDENTITY_HEADERS"


async def test_admin_routes_forbid_non_admin_roles(test_env):
    client = test_env["client"]
    resp = await client.get(
        "/api/v1/ai/admin/models",
        headers=auth_headers(user_id=STUDENT_A_ID, role="ALUMNO", correlation_id="cid-rbac-1"),
    )
    assert resp.status_code == 403
    assert resp.json()["error"] == "ADMIN_ROLE_REQUIRED"
    assert resp.headers.get("X-Correlation-Id") == "cid-rbac-1"

    ok_resp = await client.get(
        "/api/v1/ai/admin/models",
        headers=auth_headers(user_id=ADMIN_USER_ID, role="ADMIN"),
    )
    assert ok_resp.status_code == 200
