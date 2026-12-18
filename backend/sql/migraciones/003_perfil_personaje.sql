-- Migración 003: cada dato del perfil en su columna.
--
-- Antes, especie, género, linaje, patronus y animago solo vivían dentro de
-- `descripcion` y del JSONB `datos_origen`. Ahora tienen columna propia para
-- poder listarlos y revisarlos uno a uno.
--
-- Es idempotente: se puede ejecutar sobre una base ya migrada.

ALTER TABLE personaje
    ADD COLUMN IF NOT EXISTS especie  VARCHAR(60),
    ADD COLUMN IF NOT EXISTS genero   VARCHAR(40),
    ADD COLUMN IF NOT EXISTS linaje   VARCHAR(40),
    ADD COLUMN IF NOT EXISTS patronus VARCHAR(60),
    ADD COLUMN IF NOT EXISTS animagus VARCHAR(60);

-- Relleno de las fichas ya importadas: se copia del origen cuando el campo
-- coincide con el valor normalizado y no hay nada escrito a mano.
UPDATE personaje
   SET especie = NULLIF(TRIM(datos_origen -> 'attributes' ->> 'species'), '')
 WHERE especie IS NULL
   AND datos_origen -> 'attributes' ->> 'species' IS NOT NULL;

UPDATE personaje
   SET patronus = NULLIF(TRIM(datos_origen -> 'attributes' ->> 'patronus'), '')
 WHERE patronus IS NULL
   AND datos_origen -> 'attributes' ->> 'patronus' IS NOT NULL;

UPDATE personaje
   SET animagus = NULLIF(TRIM(datos_origen -> 'attributes' ->> 'animagus'), '')
 WHERE animagus IS NULL
   AND datos_origen -> 'attributes' ->> 'animagus' IS NOT NULL;

UPDATE personaje
   SET genero = CASE LOWER(TRIM(datos_origen -> 'attributes' ->> 'gender'))
                   WHEN 'male' THEN 'Masculino'
                   WHEN 'female' THEN 'Femenino'
                   WHEN 'unknown' THEN 'Desconocido'
                END
 WHERE genero IS NULL;

UPDATE personaje
   SET linaje = CASE LOWER(TRIM(datos_origen -> 'attributes' ->> 'blood_status'))
                   WHEN 'pure-blood' THEN 'Sangre pura'
                   WHEN 'half-blood' THEN 'Mestizo'
                   WHEN 'muggle-born' THEN 'Hijo de muggles'
                   WHEN 'squib' THEN 'Squib'
                END
 WHERE linaje IS NULL;
