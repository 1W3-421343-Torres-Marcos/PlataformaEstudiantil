import base64
import hashlib
import json
import os
import sys
import time
import uuid
from datetime import datetime, timezone

import bcrypt
from cryptography.hazmat.primitives.ciphers.aead import AESGCM
import psycopg

DEMO_NS = uuid.UUID("77777777-7777-4777-8777-777777777777")

ADMIN_ID = uuid.uuid5(DEMO_NS, "user:admin.demo")
PROF1_ID = uuid.uuid5(DEMO_NS, "user:prof.demo1")
PROF2_ID = uuid.uuid5(DEMO_NS, "user:prof.demo2")
TOUR_PENDING_STUDENT_ID = uuid.uuid5(DEMO_NS, "user:demo.tour001")

COURSE_ACTIVE_ID = uuid.UUID("11111111-1111-4111-8111-111111111101")
COURSE_DRAFT_ID = uuid.UUID("11111111-1111-4111-8111-111111111102")

SECTION_BASE_ID = uuid.UUID("22222222-2222-4222-8222-222222222201")
SECTION_ADV_ID = uuid.UUID("22222222-2222-4222-8222-222222222202")

CHALLENGE_PRACTICAL_ID = uuid.UUID("33333333-3333-4333-8333-333333333301")
CHALLENGE_THEORY_ID = uuid.UUID("33333333-3333-4333-8333-333333333302")
CHALLENGE_RECOVERY_ID = uuid.UUID("33333333-3333-4333-8333-333333333303")

SURVEY_PERIOD_CLOSING_ID = uuid.UUID("44444444-4444-4444-8444-444444444401")

DEMO_PASSWORD_PLAIN = "DemoPass123!"
DEMO_PASSWORD_HASH = bcrypt.hashpw(
    DEMO_PASSWORD_PLAIN.encode("utf-8"),
    bcrypt.gensalt(rounds=10, prefix=b"2a"),
).decode("utf-8")


def deterministic_totp_secret(username: str) -> str:
    digest = hashlib.sha256(f"codepath-demo-totp:{username}".encode("utf-8")).digest()
    return base64.b32encode(digest[:20]).decode("ascii")


def encrypt_totp_secret(secret_b32: str, key_b64: str) -> str:
    raw_key = base64.b64decode(key_b64.strip())
    if len(raw_key) != 32:
        raise ValueError("IAM_TOTP_ENCRYPTION_KEY debe decodificar exactamente a 32 bytes")
    iv = os.urandom(12)
    ciphertext = AESGCM(raw_key).encrypt(iv, secret_b32.encode("utf-8"), None)
    return "v1:" + base64.b64encode(iv + ciphertext).decode("ascii")


def db_connect(name_env: str, user_env: str, pass_env: str, default_db: str, default_user: str) -> psycopg.Connection:
    return psycopg.connect(
        host=os.getenv("POSTGRES_HOST", "postgres"),
        port=int(os.getenv("POSTGRES_PORT", "5432")),
        dbname=os.getenv(name_env, default_db),
        user=os.getenv(user_env, default_user),
        password=os.getenv(pass_env, ""),
        autocommit=False,
    )


def wait_for_migrations() -> None:
    targets = [
        ("db_iam", "IAM_DB_NAME", "IAM_DB_USER", "IAM_DB_PASSWORD", "iam_user", "flyway", 4),
        ("db_academic", "ACADEMIC_DB_NAME", "ACADEMIC_DB_USER", "ACADEMIC_DB_PASSWORD", "academic_user", "flyway", 11),
        ("db_gamification", "GAMIFICATION_DB_NAME", "GAMIFICATION_DB_USER", "GAMIFICATION_DB_PASSWORD", "gamification_user", "flyway", 6),
        ("db_ai", "AI_DB_NAME", "AI_DB_USER", "AI_DB_PASSWORD", "ai_user", "alembic", "010_drift_monitoring_and_cohorts"),
        ("db_engagement", "ENGAGEMENT_DB_NAME", "ENGAGEMENT_DB_USER", "ENGAGEMENT_DB_PASSWORD", "engagement_user", "flyway", 3),
        ("db_surveys_anon", "SURVEYS_ANON_DB_NAME", "SURVEYS_ANON_DB_USER", "SURVEYS_ANON_DB_PASSWORD", "surveys_anon_user", "flyway", 1),
    ]

    deadline = time.monotonic() + 90
    pending = {t[0]: t for t in targets}

    while pending:
        for db_label in list(pending.keys()):
            default_db, n_env, u_env, p_env, def_user, kind, expected = pending[db_label]
            try:
                with db_connect(n_env, u_env, p_env, default_db, def_user) as conn:
                    with conn.cursor() as cur:
                        if kind == "flyway":
                            cur.execute(
                                "SELECT COUNT(*) FROM flyway_schema_history WHERE success = TRUE"
                            )
                            count = cur.fetchone()[0]
                            if int(count) >= int(expected):
                                pending.pop(db_label)
                        else:
                            cur.execute("SELECT version_num FROM alembic_version")
                            row = cur.fetchone()
                            if row and row[0] == expected:
                                pending.pop(db_label)
            except Exception as exc:
                if time.monotonic() >= deadline:
                    raise RuntimeError(
                        f"Migraciones no completadas en {db_label}: {exc}"
                    ) from exc

        if pending:
            if time.monotonic() >= deadline:
                raise RuntimeError(
                    f"Timeout esperando migraciones Flyway/Alembic en: {', '.join(pending.keys())}"
                )
            print(f"[demo-seeder] Esperando migraciones pendientes: {', '.join(pending.keys())}")
            time.sleep(2)

    print("[demo-seeder] Todas las migraciones Flyway (5 BDs) y Alembic (db_ai) estan aplicadas.")


def build_students(count: int) -> list[tuple[uuid.UUID, str, str, str, str]]:
    students = []
    for idx in range(1, count + 1):
        username = f"demo.alu{idx:03d}"
        legajo = f"DEMO-{idx:03d}"
        email = f"{username}@codepath.edu.ar"
        uid = uuid.uuid5(DEMO_NS, f"user:{username}")
        students.append((uid, username, legajo, email, f"Alumno {idx:03d}"))
    return students


def seed_iam(students: list[tuple[uuid.UUID, str, str, str, str]], key_b64: str) -> None:
    now = datetime.now(timezone.utc)
    terms_json = json.dumps({
        "acceptAcademicRetention": True,
        "acceptSocialChatPurge": True,
        "acceptAnonymousSurveys": True,
        "acceptLlmProviders": True,
    })

    core_users = [
        (ADMIN_ID, "admin.demo", "admin.demo@codepath.edu.ar", "ADMIN", "Admin", "Demo", "ADM-DEMO"),
        (PROF1_ID, "prof.demo1", "prof.demo1@codepath.edu.ar", "PROFESOR", "Titular", "DemoUno", "PROF-DEMO-1"),
        (PROF2_ID, "prof.demo2", "prof.demo2@codepath.edu.ar", "PROFESOR", "Titular", "DemoDos", "PROF-DEMO-2"),
    ]

    with db_connect("IAM_DB_NAME", "IAM_DB_USER", "IAM_DB_PASSWORD", "db_iam", "iam_user") as conn:
        with conn.cursor() as cur:
            cur.execute(
                """
                INSERT INTO professor_whitelist (id, email, added_by, active, created_at)
                VALUES
                    (%s, 'prof.demo1@codepath.edu.ar', %s, TRUE, %s),
                    (%s, 'prof.demo2@codepath.edu.ar', %s, TRUE, %s)
                ON CONFLICT (email) DO NOTHING
                """,
                (
                    uuid.uuid5(DEMO_NS, "whitelist:prof1"),
                    ADMIN_ID,
                    now,
                    uuid.uuid5(DEMO_NS, "whitelist:prof2"),
                    ADMIN_ID,
                    now,
                ),
            )

            all_users = [
                (uid, uname, email, role, fname, lname, leg)
                for (uid, uname, email, role, fname, lname, leg) in core_users
            ] + [
                (uid, uname, email, "ALUMNO", fname, "Demo", leg)
                for (uid, uname, leg, email, fname) in students
            ] + [
                (TOUR_PENDING_STUDENT_ID, "demo.tour001", "demo.tour001@codepath.edu.ar", "ALUMNO", "Tour", "Pendiente", "DEMO-TOUR-001"),
            ]

            for uid, uname, email, role, fname, lname, leg in all_users:
                totp_enc = encrypt_totp_secret(deterministic_totp_secret(uname), key_b64)
                cur.execute(
                    """
                    INSERT INTO users (
                        id, username, email, password_hash, role, status,
                        first_name, last_name, legajo, totp_secret_encrypted,
                        totp_enabled, must_change_password, terms_accepted_at, terms_version,
                        first_login_completed, active, created_at, updated_at
                    )
                    VALUES (
                        %s, %s, %s, %s, %s, 'ACTIVE',
                        %s, %s, %s, %s,
                        TRUE, FALSE, %s, 'v1.0',
                        TRUE, TRUE, %s, %s
                    )
                    ON CONFLICT (id) DO NOTHING
                    """,
                    (uid, uname, email, DEMO_PASSWORD_HASH, role, fname, lname, leg, totp_enc, now, now, now),
                )
                cur.execute(
                    """
                    INSERT INTO terms_acceptances (id, user_id, terms_version, accepted_points, accepted_at)
                    VALUES (%s, %s, 'v1.0', %s::jsonb, %s)
                    ON CONFLICT (id) DO NOTHING
                    """,
                    (uuid.uuid5(DEMO_NS, f"terms:{uid}"), uid, terms_json, now),
                )
                cur.execute(
                    """
                    INSERT INTO user_preferences (user_id, language, theme, updated_at)
                    VALUES (%s, 'es', 'dark', %s)
                    ON CONFLICT (user_id) DO NOTHING
                    """,
                    (uid, now),
                )
        conn.commit()
    print(f"[demo-seeder] db_iam OK: 3 core + {len(students)} alumnos demo listos.")


def seed_academic(students: list[tuple[uuid.UUID, str, str, str, str]]) -> None:
    now = datetime.now(timezone.utc)
    with db_connect("ACADEMIC_DB_NAME", "ACADEMIC_DB_USER", "ACADEMIC_DB_PASSWORD", "db_academic", "academic_user") as conn:
        with conn.cursor() as cur:
            cur.execute(
                """
                INSERT INTO courses (
                    id, code, title, description, template_code, professor_id,
                    status, invite_code, invite_code_rotated_at, active, created_at, updated_at, planned_start_date
                )
                VALUES
                    (%s, 'AED-DEMO', 'Algoritmos y Estructuras (Demo MVP)',
                     'Curso activo calibrado con cohorte demo y ranking P90/P10.',
                     'ALGORITMOS_BASE', %s, 'ACTIVE', 'DEMO-AED-2026', %s, TRUE, %s, %s, %s),
                    (%s, 'SO-DEMO-DRAFT', 'Sistemas Operativos (Borrador)',
                     'Curso en estado DRAFT sin calibracion IA (valida bloqueo RF-IA-36).',
                     'ARQUITECTURA_MICROSERVICIOS', %s, 'DRAFT', 'DEMO-SO-DRAFT', %s, TRUE, %s, %s, %s)
                ON CONFLICT (id) DO NOTHING
                """,
                (
                    COURSE_ACTIVE_ID, PROF1_ID, now, now, now, now,
                    COURSE_DRAFT_ID, PROF2_ID, now, now, now, now,
                ),
            )

            cur.execute(
                """
                INSERT INTO roadmap_sections (
                    id, course_id, title, description, order_index, unlock_xp_threshold, active, created_at, updated_at
                )
                VALUES
                    (%s, %s, 'Unidad 1: Fundamentos y Recursion', 'Entrada inicial abierta a 0 XP', 0, 0, TRUE, %s, %s),
                    (%s, %s, 'Unidad 2: Estructuras y Grafos', 'Se desbloquea al superar 500 XP (PAR-08)', 1, 500, TRUE, %s, %s)
                ON CONFLICT (id) DO NOTHING
                """,
                (
                    SECTION_BASE_ID, COURSE_ACTIVE_ID, now, now,
                    SECTION_ADV_ID, COURSE_ACTIVE_ID, now, now,
                ),
            )

            cur.execute(
                """
                INSERT INTO challenges (
                    id, author_user_id, title, statement_md, category, subtype,
                    difficulty, mandatory, max_retries, language_id, starter_code,
                    theoretical_config, test_cases, is_life_recovery_pool, active, created_at, updated_at
                )
                VALUES
                    (%s, %s, 'Suma Iterativa Demo', 'Lee un entero N e imprime N * 2.',
                     'PRACTICAL', 'ALGORITHMS', 'BASICO', TRUE, 3, 71,
                     'n = int(input())\nprint(n * 2)', '{}'::jsonb,
                     '[{"stdin":"21","expectedOutput":"42","visible":true}]'::jsonb,
                     FALSE, TRUE, %s, %s),
                    (%s, %s, 'Complejidad Binaria Demo', 'Indica la complejidad temporal promedio de busqueda binaria.',
                     'THEORETICAL', 'MULTIPLE_CHOICE', 'BASICO', FALSE, 2, NULL, NULL,
                     '{"options":["O(n)","O(log n)","O(n^2)"],"correctIndex":1}'::jsonb,
                     '[]'::jsonb, FALSE, TRUE, %s, %s),
                    (%s, %s, 'Recuperacion Eco Demo', 'Lee una linea de entrada y repitela en stdout.',
                     'PRACTICAL', 'ALGORITHMS', 'BASICO', FALSE, 0, 71,
                     'print(input())', '{}'::jsonb,
                     '[{"stdin":"ok","expectedOutput":"ok","visible":true}]'::jsonb,
                     TRUE, TRUE, %s, %s)
                ON CONFLICT (id) DO NOTHING
                """,
                (
                    CHALLENGE_PRACTICAL_ID, PROF1_ID, now, now,
                    CHALLENGE_THEORY_ID, PROF1_ID, now, now,
                    CHALLENGE_RECOVERY_ID, PROF1_ID, now, now,
                ),
            )

            cur.execute(
                """
                INSERT INTO roadmap_nodes (
                    id, section_id, challenge_id, title, order_index, mandatory, active, created_at, updated_at
                )
                VALUES
                    (%s, %s, %s, '1. Suma Iterativa Demo', 0, TRUE, TRUE, %s, %s),
                    (%s, %s, %s, '2. Complejidad Binaria Demo', 0, FALSE, TRUE, %s, %s)
                ON CONFLICT (id) DO NOTHING
                """,
                (
                    uuid.uuid5(DEMO_NS, "node:1"), SECTION_BASE_ID, CHALLENGE_PRACTICAL_ID, now, now,
                    uuid.uuid5(DEMO_NS, "node:2"), SECTION_ADV_ID, CHALLENGE_THEORY_ID, now, now,
                ),
            )

            for idx, (uid, _uname, leg, email, _fname) in enumerate(students):
                xp_val = 200 + (idx % 20) * 100
                cur.execute(
                    """
                    INSERT INTO course_roster_entries (
                        id, course_id, legajo, email, active, created_by, created_at, updated_at
                    )
                    VALUES (%s, %s, %s, %s, TRUE, %s, %s, %s)
                    ON CONFLICT DO NOTHING
                    """,
                    (uuid.uuid5(DEMO_NS, f"roster:{uid}"), COURSE_ACTIVE_ID, leg, email, PROF1_ID, now, now),
                )
                cur.execute(
                    """
                    INSERT INTO course_enrollments (
                        id, course_id, student_user_id, legajo, email, status, created_at, updated_at
                    )
                    VALUES (%s, %s, %s, %s, %s, 'VALIDATED', %s, %s)
                    ON CONFLICT (course_id, student_user_id) DO NOTHING
                    """,
                    (uuid.uuid5(DEMO_NS, f"enroll:{uid}"), COURSE_ACTIVE_ID, uid, leg, email, now, now),
                )
                cur.execute(
                    """
                    INSERT INTO student_course_xp_cache (
                        course_id, student_user_id, total_xp, updated_at, wallet_version, current_lives, recovery_required
                    )
                    VALUES (%s, %s, %s, %s, 1, 3, FALSE)
                    ON CONFLICT (course_id, student_user_id) DO NOTHING
                    """,
                    (COURSE_ACTIVE_ID, uid, xp_val, now),
                )

            # Marcar usuarios demo existentes como COMPLETED en Guided Tour (F5.1)
            completed_tour_users = [
                (ADMIN_ID, "ADMIN"),
                (PROF1_ID, "PROFESOR"),
                (PROF2_ID, "PROFESOR"),
            ] + [(uid, "ALUMNO") for (uid, _u, _l, _e, _f) in students]
            for t_uid, t_role in completed_tour_users:
                cur.execute(
                    """
                    INSERT INTO user_guided_tour_progress (
                        user_id, user_role, status, general_completed_at, role_tour_completed_at,
                        role_exercise_payload_json, redemption_tour_completed_at, created_at, updated_at
                    )
                    VALUES (%s, %s, 'COMPLETED', %s, %s, '{"completedSteps":[]}'::jsonb, %s, %s, %s)
                    ON CONFLICT (user_id) DO NOTHING
                    """,
                    (t_uid, t_role, now, now, now, now, now),
                )

            # Alumno demo sin tour completado para probar bloqueo 403 GUIDED_TOUR_REQUIRED
            cur.execute(
                """
                INSERT INTO course_roster_entries (
                    id, course_id, legajo, email, active, created_by, created_at, updated_at
                )
                VALUES (%s, %s, 'DEMO-TOUR-001', 'demo.tour001@codepath.edu.ar', TRUE, %s, %s, %s)
                ON CONFLICT DO NOTHING
                """,
                (uuid.uuid5(DEMO_NS, f"roster:{TOUR_PENDING_STUDENT_ID}"), COURSE_ACTIVE_ID, PROF1_ID, now, now),
            )
            cur.execute(
                """
                INSERT INTO course_enrollments (
                    id, course_id, student_user_id, legajo, email, status, created_at, updated_at
                )
                VALUES (%s, %s, %s, 'DEMO-TOUR-001', 'demo.tour001@codepath.edu.ar', 'VALIDATED', %s, %s)
                ON CONFLICT (course_id, student_user_id) DO NOTHING
                """,
                (uuid.uuid5(DEMO_NS, f"enroll:{TOUR_PENDING_STUDENT_ID}"), COURSE_ACTIVE_ID, TOUR_PENDING_STUDENT_ID, now, now),
            )
            cur.execute(
                """
                INSERT INTO student_course_xp_cache (
                    course_id, student_user_id, total_xp, updated_at, wallet_version, current_lives, recovery_required
                )
                VALUES (%s, %s, 0, %s, 1, 3, FALSE)
                ON CONFLICT (course_id, student_user_id) DO NOTHING
                """,
                (COURSE_ACTIVE_ID, TOUR_PENDING_STUDENT_ID, now),
            )
        conn.commit()
    print(f"[demo-seeder] db_academic OK: AED-DEMO (ACTIVE) + SO-DEMO-DRAFT (DRAFT) + {len(students)} inscriptos.")


def seed_gamification(students: list[tuple[uuid.UUID, str, str, str, str]]) -> None:
    now = datetime.now(timezone.utc)
    with db_connect("GAMIFICATION_DB_NAME", "GAMIFICATION_DB_USER", "GAMIFICATION_DB_PASSWORD", "db_gamification", "gamification_user") as conn:
        with conn.cursor() as cur:
            cur.execute(
                """
                INSERT INTO course_gamification_configs (
                    course_id, professor_id, course_title, course_status, grades_confirmed, updated_at
                )
                VALUES
                    (%s, %s, 'Algoritmos y Estructuras (Demo MVP)', 'ACTIVE', FALSE, %s),
                    (%s, %s, 'Sistemas Operativos (Borrador)', 'DRAFT', FALSE, %s)
                ON CONFLICT (course_id) DO NOTHING
                """,
                (COURSE_ACTIVE_ID, PROF1_ID, now, COURSE_DRAFT_ID, PROF2_ID, now),
            )
            cur.execute(
                """
                INSERT INTO course_mandatory_challenges (course_id, challenge_id)
                VALUES (%s, %s)
                ON CONFLICT (course_id, challenge_id) DO NOTHING
                """,
                (COURSE_ACTIVE_ID, CHALLENGE_PRACTICAL_ID),
            )

            for idx, (uid, _uname, leg, email, _fname) in enumerate(students):
                xp_val = 200 + (idx % 20) * 100
                coins_val = 100 + (idx % 5) * 50
                zone = "P90" if idx < 12 else ("P10" if idx >= len(students) - 12 else "NEUTRAL")
                cur.execute(
                    """
                    INSERT INTO course_student_wallets (
                        id, course_id, student_user_id, legajo, email,
                        total_xp, available_coins, blocked_coins,
                        current_lives, max_lives, historical_lives_lost,
                        completed_challenges_count, badges_count, recovery_required,
                        wallet_version, created_at, updated_at, last_ranking_zone, survey_gate_satisfied
                    )
                    VALUES (
                        %s, %s, %s, %s, %s,
                        %s, %s, 0,
                        3, 3, 0,
                        %s, 0, FALSE,
                        1, %s, %s, %s, %s
                    )
                    ON CONFLICT (course_id, student_user_id) DO NOTHING
                    """,
                    (
                        uuid.uuid5(DEMO_NS, f"wallet:{uid}"),
                        COURSE_ACTIVE_ID,
                        uid,
                        leg,
                        email,
                        xp_val,
                        coins_val,
                        1 if xp_val >= 500 else 0,
                        now,
                        now,
                        zone,
                        idx < 8,
                    ),
                )
                cur.execute(
                    """
                    INSERT INTO wallet_ledger (
                        id, course_id, student_user_id, source_event_id, entry_type,
                        xp_delta, coins_delta, blocked_coins_delta,
                        xp_balance_after, coins_balance_after, metadata_json, created_at
                    )
                    VALUES (%s, %s, %s, %s, 'DEMO_SEED', %s, %s, 0, %s, %s, '{}'::jsonb, %s)
                    ON CONFLICT (source_event_id, entry_type) DO NOTHING
                    """,
                    (
                        uuid.uuid5(DEMO_NS, f"ledger:{uid}"),
                        COURSE_ACTIVE_ID,
                        uid,
                        uuid.uuid5(DEMO_NS, f"seed-evt:{uid}"),
                        xp_val,
                        coins_val,
                        xp_val,
                        coins_val,
                        now,
                    ),
                )

            # Billetera inicial para demo.tour001 (sin tour completado)
            cur.execute(
                """
                INSERT INTO course_student_wallets (
                    id, course_id, student_user_id, legajo, email,
                    total_xp, available_coins, blocked_coins,
                    current_lives, max_lives, historical_lives_lost,
                    completed_challenges_count, badges_count, recovery_required,
                    wallet_version, created_at, updated_at, last_ranking_zone, survey_gate_satisfied
                )
                VALUES (
                    %s, %s, %s, 'DEMO-TOUR-001', 'demo.tour001@codepath.edu.ar',
                    0, 0, 0, 3, 3, 0, 0, 0, FALSE,
                    1, %s, %s, 'NEUTRAL', FALSE
                )
                ON CONFLICT (course_id, student_user_id) DO NOTHING
                """,
                (uuid.uuid5(DEMO_NS, f"wallet:{TOUR_PENDING_STUDENT_ID}"), COURSE_ACTIVE_ID, TOUR_PENDING_STUDENT_ID, now, now),
            )
        conn.commit()
    print(f"[demo-seeder] db_gamification OK: {len(students)} billeteras + Ledger demo listos.")


def seed_ai() -> None:
    now = datetime.now(timezone.utc)
    par14 = json.dumps({"avgTolerance": 5, "dimTolerance": 10})
    details = json.dumps({"source": "demo-seeder", "mock": True})
    transcript = json.dumps([
        {"role": "user", "content": "Como planteo la suma iterativa sin desbordar indices?"},
        {"role": "assistant", "content": "Revisa tu acumulador y la condicion de corte del ciclo."},
    ])
    expected = json.dumps({"autonomy": 80, "clarity": 80, "progression": 80, "limits": 90, "efficiency": 80})

    with db_connect("AI_DB_NAME", "AI_DB_USER", "AI_DB_PASSWORD", "db_ai", "ai_user") as conn:
        with conn.cursor() as cur:
            cur.execute(
                """
                INSERT INTO course_ai_projections (course_id, professor_id, title, status, updated_at)
                VALUES
                    (%s, %s, 'Algoritmos y Estructuras (Demo MVP)', 'ACTIVE', %s),
                    (%s, %s, 'Sistemas Operativos (Borrador)', 'DRAFT', %s)
                ON CONFLICT (course_id) DO NOTHING
                """,
                (COURSE_ACTIVE_ID, PROF1_ID, now, COURSE_DRAFT_ID, PROF2_ID, now),
            )
            cur.execute(
                """
                INSERT INTO platform_model_calibrations (
                    id, model_id, model_version, rubric_version,
                    avg_deviation, max_dim_deviation, passed,
                    par14_snapshot, details_json, executed_by, executed_at
                )
                VALUES (
                    %s, 'mock/codepath-evaluator-v1', '2026.1', 'v1.0.0',
                    1.8, 3.0, TRUE, %s::jsonb, %s::jsonb, %s, %s
                )
                ON CONFLICT (id) DO NOTHING
                """,
                (uuid.uuid5(DEMO_NS, "ai-plat-cal"), par14, details, ADMIN_ID, now),
            )
            cur.execute(
                """
                INSERT INTO golden_set_cases (
                    id, scope, course_id, title, transcript_json, expected_scores_json, created_by, active, created_at
                )
                VALUES (%s, 'COURSE', %s, 'Golden Set Curso Demo', %s::jsonb, %s::jsonb, %s, TRUE, %s)
                ON CONFLICT (id) DO NOTHING
                """,
                (uuid.uuid5(DEMO_NS, "ai-gs-course"), COURSE_ACTIVE_ID, transcript, expected, PROF1_ID, now),
            )
            cur.execute(
                """
                INSERT INTO course_calibrations (
                    id, course_id, model_id, model_version, rubric_version,
                    avg_deviation, max_dim_deviation, passed,
                    par14_snapshot, details_json, executed_by, executed_at
                )
                VALUES (
                    %s, %s, 'mock/codepath-evaluator-v1', '2026.1', 'v1.0.0',
                    2.1, 4.0, TRUE, %s::jsonb, %s::jsonb, %s, %s
                )
                ON CONFLICT (id) DO NOTHING
                """,
                (uuid.uuid5(DEMO_NS, "ai-course-cal"), COURSE_ACTIVE_ID, par14, details, PROF1_ID, now),
            )
        conn.commit()
    print("[demo-seeder] db_ai OK: Nivel 1 + Nivel 2 AED-DEMO calibrados; SO-DEMO-DRAFT sin calibrar.")


def seed_engagement(students: list[tuple[uuid.UUID, str, str, str, str]]) -> None:
    now = datetime.now(timezone.utc)
    counters = json.dumps({
        "mandatoryChallengesCount": 1,
        "mandatoryCompletions": 60,
        "challengesSubmitted": 150,
        "challengesCompleted": 120,
        "challengesFailed": 30,
        "zeroLivesEpisodes": 5,
        "lifeRecoveriesCompleted": 4,
        "aiEvaluationsCount": 120,
        "aiModifierSum": 600.0,
        "jailbreakIncidentsCount": 0,
    })

    with db_connect("ENGAGEMENT_DB_NAME", "ENGAGEMENT_DB_USER", "ENGAGEMENT_DB_PASSWORD", "db_engagement", "engagement_user") as conn:
        with conn.cursor() as cur:
            core_proj = [
                (ADMIN_ID, "admin.demo", "admin.demo@codepath.edu.ar", "ADMIN"),
                (PROF1_ID, "prof.demo1", "prof.demo1@codepath.edu.ar", "PROFESOR"),
                (PROF2_ID, "prof.demo2", "prof.demo2@codepath.edu.ar", "PROFESOR"),
            ] + [
                (uid, uname, email, "ALUMNO")
                for (uid, uname, _leg, email, _fname) in students
            ]
            for uid, uname, email, role in core_proj:
                cur.execute(
                    """
                    INSERT INTO user_engagement_projections (user_id, username, email, role, registered_at, updated_at)
                    VALUES (%s, %s, %s, %s, %s, %s)
                    ON CONFLICT (user_id) DO NOTHING
                    """,
                    (uid, uname, email, role, now, now),
                )

            cur.execute(
                """
                INSERT INTO course_engagement_projections (
                    course_id, professor_id, title, course_status, grades_confirmed,
                    enrolled_count, status_counts_json, kpi_counters_json, updated_at
                )
                VALUES
                    (%s, %s, 'Algoritmos y Estructuras (Demo MVP)', 'ACTIVE', FALSE, %s, '{}'::jsonb, %s::jsonb, %s),
                    (%s, %s, 'Sistemas Operativos (Borrador)', 'DRAFT', FALSE, 0, '{}'::jsonb, '{}'::jsonb, %s)
                ON CONFLICT (course_id) DO NOTHING
                """,
                (COURSE_ACTIVE_ID, PROF1_ID, len(students), counters, now, COURSE_DRAFT_ID, PROF2_ID, now),
            )

            for uid, _uname, leg, email, _fname in students:
                cur.execute(
                    """
                    INSERT INTO course_enrollments_projection (
                        course_id, student_user_id, legajo, email, enrollment_status, enrolled_at
                    )
                    VALUES (%s, %s, %s, %s, 'VALIDATED', %s)
                    ON CONFLICT (course_id, student_user_id) DO NOTHING
                    """,
                    (COURSE_ACTIVE_ID, uid, leg, email, now),
                )

            cur.execute(
                """
                INSERT INTO survey_periods (
                    id, survey_kind, target_scope_id, title, active, opens_at, created_at
                )
                VALUES (%s, 'COURSE_CLOSING', %s, 'Encuesta CSAT Demo — Algoritmos', TRUE, %s, %s)
                ON CONFLICT (survey_kind, target_scope_id) DO NOTHING
                """,
                (SURVEY_PERIOD_CLOSING_ID, str(COURSE_ACTIVE_ID), now, now),
            )

            for idx in range(8):
                uid = students[idx][0]
                status = "COMPLETED" if idx < 6 else "DECLINED"
                cur.execute(
                    """
                    INSERT INTO survey_completions (
                        id, survey_period_id, user_id, status, recorded_at
                    )
                    VALUES (%s, %s, %s, %s, %s)
                    ON CONFLICT (survey_period_id, user_id) DO NOTHING
                    """,
                    (uuid.uuid5(DEMO_NS, f"survey-comp:{uid}"), SURVEY_PERIOD_CLOSING_ID, uid, status, now),
                )
        conn.commit()

    comments = [
        "Excelente guia paso a paso sin revelar soluciones.",
        "Consignas claras y feedback util del evaluador.",
        "Buen ritmo de desafios obligatorios y practicas.",
        "Muy claro el sandbox Judge0.",
        "La rubrica 30/25/20/15/10 ayudo a mejorar.",
        "Propongo sumar mas ejemplos de casos borde.",
    ]
    with db_connect("SURVEYS_ANON_DB_NAME", "SURVEYS_ANON_DB_USER", "SURVEYS_ANON_DB_PASSWORD", "db_surveys_anon", "surveys_anon_user") as conn:
        with conn.cursor() as cur:
            for idx, comment in enumerate(comments):
                row_id = uuid.uuid5(DEMO_NS, f"anon-csat:{COURSE_ACTIVE_ID}:{idx}")
                d1 = 5 if idx < 4 else 4
                d2 = 4 if idx % 2 == 0 else 5
                d3 = 4
                cur.execute(
                    """
                    INSERT INTO anonymous_survey_responses (
                        id, survey_kind, target_scope_id, batch_window,
                        dim_1_score, dim_2_score, dim_3_score, comment_text
                    )
                    VALUES (%s, 'COURSE_CLOSING', %s, '2026-12-16', %s, %s, %s, %s)
                    ON CONFLICT (id) DO NOTHING
                    """,
                    (row_id, str(COURSE_ACTIVE_ID), d1, d2, d3, comment),
                )
        conn.commit()
    print("[demo-seeder] db_engagement + db_surveys_anon OK: 6 respuestas anonimas + 2 abstenciones.")


def main() -> int:
    key_b64 = os.getenv("IAM_TOTP_ENCRYPTION_KEY", "")
    if not key_b64.strip():
        raise RuntimeError("IAM_TOTP_ENCRYPTION_KEY es obligatorio para cifrar secretos TOTP demo.")
    student_count = max(12, int(os.getenv("DEMO_STUDENT_COUNT", "120")))
    wait_for_migrations()
    students = build_students(student_count)
    seed_iam(students, key_b64)
    seed_academic(students)
    seed_gamification(students)
    seed_ai()
    seed_engagement(students)
    print(f"[demo-seeder] COMPLETADO de forma idempotente (student_count={student_count}).")
    return 0


if __name__ == "__main__":
    try:
        sys.exit(main())
    except Exception as exc:
        print(f"[demo-seeder] ERROR: {exc}", file=sys.stderr)
        sys.exit(1)
