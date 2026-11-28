-- Registro durable de solicitudes de creación ya procesadas.
-- La unicidad (principal, operacion, clave) es la garantía real: la decide la base
-- de datos, no la memoria de una instancia, así que sobrevive a reinicios y a varias réplicas.
CREATE TABLE solicitudes_idempotentes (
    id BIGSERIAL PRIMARY KEY,
    principal VARCHAR(100) NOT NULL,   -- usuario autenticado: aísla las claves entre usuarios
    operacion VARCHAR(40)  NOT NULL,   -- p. ej. CREAR_ALUMNO: la misma clave no cruza operaciones
    clave     VARCHAR(100) NOT NULL,   -- valor del encabezado Idempotency-Key
    huella    VARCHAR(64)  NOT NULL,   -- SHA-256 hexadecimal del contenido canónico
    creada_en TIMESTAMP    NOT NULL,
    -- Instantánea de la respuesta original. Se llena en la MISMA transacción que
    -- reclama la clave, por eso son anulables sólo durante esa transacción.
    -- Sin FK a alumnos: borrar un alumno no debe impedirse por una clave vieja.
    alumno_id           BIGINT,
    respuesta_matricula VARCHAR(30),
    respuesta_nombre    VARCHAR(120),
    respuesta_correo    VARCHAR(160),
    respuesta_estatus   VARCHAR(20),
    CONSTRAINT uk_idempotencia UNIQUE (principal, operacion, clave),
    CONSTRAINT ck_idempotencia_huella CHECK (huella ~ '^[0-9a-f]{64}$'),
    CONSTRAINT ck_idempotencia_clave CHECK (LENGTH(clave) BETWEEN 8 AND 100)
);
-- Apoya la depuración periódica de claves antiguas.
CREATE INDEX ix_solicitudes_idempotentes_creada ON solicitudes_idempotentes(creada_en);
