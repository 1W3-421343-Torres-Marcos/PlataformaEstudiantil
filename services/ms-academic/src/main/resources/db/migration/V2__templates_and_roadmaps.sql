CREATE TABLE course_templates (
    code VARCHAR(64) PRIMARY KEY,
    name VARCHAR(150) NOT NULL,
    description TEXT NOT NULL,
    default_sections_json JSONB NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

INSERT INTO course_templates (code, name, description, default_sections_json, active)
VALUES
    (
        'ALGORITMOS_BASE',
        'Algoritmos y Estructuras de Datos',
        'Plantilla lineal de 3 modulos: fundamentos, estructuras y grafos.',
        '[{"title":"Fundamentos y Complejidad","description":"Variables, ciclos y analisis asintotico","orderIndex":0},{"title":"Estructuras Lineales y Arboles","description":"Listas, pilas, colas y arboles binarios","orderIndex":1},{"title":"Grafos y Programacion Dinamica","description":"Recorridos BFS/DFS y caminos minimos","orderIndex":2}]'::jsonb,
        TRUE
    ),
    (
        'PROGRAMACION_WEB',
        'Desarrollo Web Fullstack',
        'Plantilla lineal de 3 modulos: HTML/CSS/TS, APIs REST y persistencia.',
        '[{"title":"Frontend Moderno","description":"Componentes, estado y accesibilidad","orderIndex":0},{"title":"APIs REST y Seguridad","description":"Controladores, validacion y autenticacion","orderIndex":1},{"title":"Persistencia y Despliegue","description":"Migraciones, cache y contenedores","orderIndex":2}]'::jsonb,
        TRUE
    ),
    (
        'ARQUITECTURA_MICROSERVICIOS',
        'Arquitectura de Microservicios',
        'Plantilla lineal de 3 modulos: limites de dominio, mensajeria y observabilidad.',
        '[{"title":"Database-per-Service y Contratos","description":"OpenAPI, AsyncAPI y aislamiento","orderIndex":0},{"title":"Mensajeria Resiliente","description":"Topic exchanges, idempotencia y DLQ","orderIndex":1},{"title":"Trazabilidad y Pruebas de Carga","description":"Correlation IDs, metricas y k6","orderIndex":2}]'::jsonb,
        TRUE
    );

CREATE TABLE roadmap_sections (
    id UUID PRIMARY KEY,
    course_id UUID NOT NULL REFERENCES courses (id),
    title VARCHAR(200) NOT NULL,
    description TEXT,
    order_index INT NOT NULL,
    unlock_xp_threshold INT NOT NULL DEFAULT 0,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    deleted_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE UNIQUE INDEX uq_roadmap_section_course_order_active
    ON roadmap_sections (course_id, order_index)
    WHERE active = TRUE;

CREATE INDEX idx_roadmap_sections_course_active
    ON roadmap_sections (course_id, active);

CREATE TABLE roadmap_nodes (
    id UUID PRIMARY KEY,
    section_id UUID NOT NULL REFERENCES roadmap_sections (id),
    challenge_id UUID,
    title VARCHAR(200) NOT NULL,
    order_index INT NOT NULL,
    mandatory BOOLEAN NOT NULL DEFAULT TRUE,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    deleted_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_roadmap_nodes_section_active
    ON roadmap_nodes (section_id, active, order_index);

CREATE TABLE student_course_xp_cache (
    course_id UUID NOT NULL REFERENCES courses (id),
    student_user_id UUID NOT NULL,
    total_xp INT NOT NULL DEFAULT 0,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (course_id, student_user_id)
);
