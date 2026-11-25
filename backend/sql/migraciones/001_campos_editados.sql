-- Migración 001: precedencia por campo en la reimportación (contrato 4.2).
-- Idempotente: se puede aplicar sobre un volumen ya creado sin borrar datos.

ALTER TABLE personaje
    ADD COLUMN IF NOT EXISTS campos_editados TEXT[] NOT NULL DEFAULT '{}';

ALTER TABLE personaje
    ADD COLUMN IF NOT EXISTS origen_actualizado_en TIMESTAMPTZ;
