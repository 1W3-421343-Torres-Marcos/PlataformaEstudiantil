CREATE TABLE global_parameters (
    code VARCHAR(16) PRIMARY KEY,
    name VARCHAR(128) NOT NULL,
    description TEXT NOT NULL,
    value_type VARCHAR(32) NOT NULL CHECK (value_type IN ('INT', 'PERCENT', 'STRING', 'JSON_OBJECT', 'JSON_ARRAY')),
    value_json JSONB NOT NULL,
    default_value_json JSONB NOT NULL,
    version INT NOT NULL DEFAULT 1,
    updated_by UUID,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE global_parameter_history (
    id UUID PRIMARY KEY,
    parameter_code VARCHAR(16) NOT NULL REFERENCES global_parameters (code),
    previous_value_json JSONB NOT NULL,
    new_value_json JSONB NOT NULL,
    effective_from TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_by UUID NOT NULL,
    version INT NOT NULL
);

CREATE INDEX idx_global_param_history_code_date
    ON global_parameter_history (parameter_code, effective_from DESC);

CREATE TABLE user_preferences (
    user_id UUID PRIMARY KEY REFERENCES users (id),
    language VARCHAR(10) NOT NULL DEFAULT 'es',
    theme VARCHAR(16) NOT NULL DEFAULT 'dark',
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

INSERT INTO global_parameters (code, name, description, value_type, value_json, default_value_json, version)
VALUES
    ('PAR-01', 'XP base por dificultad', 'Puntos de experiencia base por desafio (Basico/Medio/Avanzado)', 'JSON_OBJECT', '{"BASICO":100,"MEDIO":250,"AVANZADO":500}'::jsonb, '{"BASICO":100,"MEDIO":250,"AVANZADO":500}'::jsonb, 1),
    ('PAR-02', 'XP desafios LLM', 'Puntos de experiencia para desafios personalizados generados por LLM', 'JSON_OBJECT', '{"BASICO":10,"MEDIO":20,"AVANZADO":30}'::jsonb, '{"BASICO":10,"MEDIO":20,"AVANZADO":30}'::jsonb, 1),
    ('PAR-03', 'Monedas por obligatoriedad', 'Monedas otorgadas segun desafio obligatorio u opcional', 'JSON_OBJECT', '{"OBLIGATORIO":100,"OPCIONAL":50}'::jsonb, '{"OBLIGATORIO":100,"OPCIONAL":50}'::jsonb, 1),
    ('PAR-04', 'Variacion calidad y tiempo', 'Porcentaje de variacion por calidad y tiempo de resolucion', 'PERCENT', '15'::jsonb, '15'::jsonb, 1),
    ('PAR-05', 'Modificador evaluador IA', 'Porcentaje maximo de ajuste (+/-%) aplicado por el evaluador de IA', 'PERCENT', '20'::jsonb, '20'::jsonb, 1),
    ('PAR-06', 'Precio vida adicional', 'Precio en monedas del curso para adquirir 1 vida adicional', 'INT', '300'::jsonb, '300'::jsonb, 1),
    ('PAR-07', 'Precio equipamiento', 'Precio en monedas del curso para adquirir escudo o equipamiento', 'INT', '500'::jsonb, '500'::jsonb, 1),
    ('PAR-08', 'Umbral XP desbloqueo seccion', 'Umbral de XP requerido para desbloquear la siguiente seccion lineal', 'INT', '500'::jsonb, '500'::jsonb, 1),
    ('PAR-09', 'Curva 10 niveles XP', 'Umbrales acumulados de XP para los 10 niveles cosmeticos', 'JSON_ARRAY', '[0,250,600,1100,1800,2800,4200,6000,8500,12000]'::jsonb, '[0,250,600,1100,1800,2800,4200,6000,8500,12000]'::jsonb, 1),
    ('PAR-10', 'Muestreo auditoria IA', 'Porcentaje de evaluaciones muestreadas para auditoria humana', 'PERCENT', '10'::jsonb, '10'::jsonb, 1),
    ('PAR-11', 'Similitud anti-fuga', 'Umbral porcentual maximo de similitud AST/texto permitido al tutor IA', 'PERCENT', '70'::jsonb, '70'::jsonb, 1),
    ('PAR-12', 'Vidas iniciales y maximo', 'Cantidad de vidas al iniciar curso y tope maximo permitido', 'JSON_OBJECT', '{"initial":3,"max":3}'::jsonb, '{"initial":3,"max":3}'::jsonb, 1),
    ('PAR-13', 'Maximo reintentos desafio', 'Tope configurable de reintentos permitidos antes de descontar vida', 'JSON_OBJECT', '{"max":3,"default":0}'::jsonb, '{"max":3,"default":0}'::jsonb, 1),
    ('PAR-14', 'Tolerancia calibracion Golden Set', 'Tolerancia maxima en puntos promedio y por dimension en calibracion IA', 'JSON_OBJECT', '{"avgTolerance":5,"dimTolerance":10}'::jsonb, '{"avgTolerance":5,"dimTolerance":10}'::jsonb, 1),
    ('PAR-15', 'Periodicidad re-calibracion', 'Criterio de re-calibracion periodica y ante cambio de version del modelo', 'STRING', '"MONTHLY_AND_ON_MODEL_VERSION_CHANGE"'::jsonb, '"MONTHLY_AND_ON_MODEL_VERSION_CHANGE"'::jsonb, 1),
    ('PAR-16', 'Conservacion academica', 'Anos de conservacion academica tras el cierre del curso', 'INT', '5'::jsonb, '5'::jsonb, 1),
    ('PAR-17', 'Preaviso vencimiento retencion', 'Dias de antelacion para alerta de vencimiento de retencion academica', 'INT', '90'::jsonb, '90'::jsonb, 1),
    ('PAR-18', 'Minimo respuestas encuesta', 'Cantidad minima de respuestas para habilitar resultados agregados CSAT', 'INT', '5'::jsonb, '5'::jsonb, 1);
