-- Migración 002: año de nacimiento, identificador de origen, casa «Sin casa» y
-- tabla de pendientes de revisión humana. Idempotente sobre un volumen ya creado.

ALTER TABLE personaje
    ADD COLUMN IF NOT EXISTS anio_nacimiento SMALLINT
        CHECK (anio_nacimiento BETWEEN 1000 AND 2026);

ALTER TABLE personaje
    ADD COLUMN IF NOT EXISTS origen_id UUID;

-- El dominio tenía 'SinCasa'; ahora el valor visible es 'Sin casa'.
ALTER DOMAIN casa_hogwarts DROP CONSTRAINT IF EXISTS casa_hogwarts_check;
ALTER DOMAIN casa_hogwarts ADD CONSTRAINT casa_hogwarts_check
    CHECK (VALUE IN ('Gryffindor', 'Slytherin', 'Ravenclaw', 'Hufflepuff', 'Sin casa'));

UPDATE personaje SET casa = 'Sin casa' WHERE casa = 'SinCasa';

ALTER TYPE tipo_varita ALTER ATTRIBUTE nucleo TYPE VARCHAR(60);

CREATE TABLE IF NOT EXISTS revision_pendiente (
    id               UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    personaje_id     UUID NOT NULL REFERENCES personaje (id) ON DELETE CASCADE,
    campo            VARCHAR(40) NOT NULL,
    valor_origen     TEXT,
    valor_propuesto  TEXT,
    motivo           VARCHAR(20) NOT NULL CHECK (motivo IN (
                         'DESCONOCIDO', 'AMBIGUO', 'FUERA_DE_RANGO',
                         'SOBRE_LIMITE', 'FORMATO', 'APROXIMADO')),
    sugerencias      TEXT[] NOT NULL DEFAULT '{}',
    estado           VARCHAR(12) NOT NULL DEFAULT 'PENDIENTE'
                         CHECK (estado IN ('PENDIENTE', 'ACEPTADO', 'DESCARTADO')),
    resuelto_por     VARCHAR(120),
    resuelto_en      TIMESTAMPTZ,
    creado_en        TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (personaje_id, campo, valor_origen)
);

CREATE INDEX IF NOT EXISTS ix_revision_estado ON revision_pendiente (estado);
