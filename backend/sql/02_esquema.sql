-- Esquema del anuario: material, usuario, importacion y personaje (con herencia).

CREATE TABLE material (
    sha256     CHAR(64) PRIMARY KEY,
    tipo       VARCHAR(16) NOT NULL CHECK (tipo IN ('RETRATO', 'AUTORRETRATO', 'VIDEO')),
    mime       VARCHAR(60) NOT NULL,
    bytes      BIGINT NOT NULL CHECK (bytes > 0),
    duracion_s SMALLINT CHECK (duracion_s IS NULL OR duracion_s BETWEEN 1 AND 60),
    ruta       TEXT NOT NULL,
    creado_en  TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE usuario (
    id         UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    correo     VARCHAR(120) NOT NULL UNIQUE,
    hash_clave TEXT NOT NULL,
    rol        VARCHAR(16) NOT NULL CHECK (rol IN ('VISITANTE', 'AUROR', 'ADMIN')),
    creado_en  TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE importacion (
    id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    iniciada_en   TIMESTAMPTZ NOT NULL DEFAULT now(),
    finalizada_en TIMESTAMPTZ,
    ultima_pagina INTEGER NOT NULL DEFAULT 0,
    registros     INTEGER NOT NULL DEFAULT 0,
    descartados   INTEGER NOT NULL DEFAULT 0,
    estado        VARCHAR(16) NOT NULL CHECK (estado IN ('EN_CURSO', 'OK', 'ERROR'))
);

CREATE TABLE personaje (
    id               UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    slug             VARCHAR(80) NOT NULL UNIQUE,
    nombre           VARCHAR(120) NOT NULL,
    casa             casa_hogwarts NOT NULL,
    rol              VARCHAR(40),
    anio_nacimiento  SMALLINT CHECK (anio_nacimiento BETWEEN 1000 AND 2026),
    -- Fecha y lugar de nacimiento normalizados del texto libre de PotterDB.
    fecha_nacimiento DATE,
    lugar_nacimiento VARCHAR(120),
    pais_nacimiento  VARCHAR(60),
    -- Trazabilidad con PotterDB: el slug sigue siendo la clave natural.
    origen_id        UUID,
    alias            TEXT[] NOT NULL DEFAULT '{}',
    varita           tipo_varita,
    ubicacion_muggle tipo_ubicacion,
    -- Perfil: cada dato de PotterDB en su columna, no dentro de la descripción.
    especie          VARCHAR(60),
    genero           VARCHAR(40),
    linaje           VARCHAR(40),
    patronus         VARCHAR(60),
    animagus         VARCHAR(60),
    datos_origen     JSONB NOT NULL DEFAULT '{}'::jsonb,
    -- Procedencia por campo: lo que ha tocado el anuario no lo pisa PotterDB.
    campos_editados  TEXT[] NOT NULL DEFAULT '{}',
    origen_actualizado_en TIMESTAMPTZ,
    retrato_sha      CHAR(64) REFERENCES material (sha256),
    autorretrato_sha CHAR(64) REFERENCES material (sha256),
    video_sha        CHAR(64) REFERENCES material (sha256),
    eliminado        BOOLEAN NOT NULL DEFAULT false,
    creado_en        TIMESTAMPTZ NOT NULL DEFAULT now(),
    actualizado_en   TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- Herencia de tablas: el personal del castillo comparte identidad con el
-- personaje y añade su cargo. Una consulta a `personaje` los devuelve también.
CREATE TABLE personal_hogwarts (
    cargo        VARCHAR(60),
    departamento VARCHAR(80)
) INHERITS (personaje);

-- Datos dudosos de la importación: los revisa una persona en el escritorio.
CREATE TABLE revision_pendiente (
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
    -- Reimportar la misma ficha no duplica ni vuelve a preguntar lo resuelto.
    UNIQUE (personaje_id, campo, valor_origen)
);

CREATE INDEX ix_revision_estado ON revision_pendiente (estado);

-- Array de alias: búsqueda directa por cualquiera de ellos sin JOIN.
CREATE INDEX ix_alias ON personaje USING GIN (alias);

-- Búsqueda textual de nombre y descripción.
CREATE INDEX ix_busqueda ON personaje
    USING GIN (to_tsvector('spanish'::regconfig, nombre || ' ' || coalesce(descripcion, '')));

CREATE INDEX ix_casa ON personaje (casa);
CREATE INDEX ix_actualizado ON personaje (actualizado_en DESC);

CREATE OR REPLACE FUNCTION tocar_actualizado() RETURNS trigger AS $$
BEGIN
    NEW.actualizado_en := now();
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER tr_personaje_actualizado
    BEFORE UPDATE ON personaje
    FOR EACH ROW EXECUTE FUNCTION tocar_actualizado();
