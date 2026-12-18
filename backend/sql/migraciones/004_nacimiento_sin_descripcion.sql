-- Migración 004: fecha y lugar de nacimiento; la descripción se va.
--
-- La descripción mezclaba datos que ahora tienen su columna (especie, género,
-- linaje, patronus, animago) y texto que ya vive en el bloque editorial del XML.
-- Se quita la columna y se añaden los tres datos de nacimiento.
--
-- Es idempotente: se puede ejecutar sobre una base ya migrada.

ALTER TABLE personaje
    ADD COLUMN IF NOT EXISTS fecha_nacimiento DATE,
    ADD COLUMN IF NOT EXISTS lugar_nacimiento VARCHAR(120),
    ADD COLUMN IF NOT EXISTS pais_nacimiento  VARCHAR(60);

-- Relleno de las fichas ya importadas: del texto de origen se saca el país
-- cuando es uno de los admitidos y la fecha cuando viene completa.
UPDATE personaje
   SET pais_nacimiento = CASE
           WHEN datos_origen -> 'attributes' ->> 'born' ILIKE '%great britain%' THEN 'Reino Unido'
           WHEN datos_origen -> 'attributes' ->> 'born' ILIKE '%united kingdom%' THEN 'Reino Unido'
           WHEN datos_origen -> 'attributes' ->> 'born' ILIKE '%england%' THEN 'Reino Unido'
           WHEN datos_origen -> 'attributes' ->> 'born' ILIKE '%scotland%' THEN 'Reino Unido'
           WHEN datos_origen -> 'attributes' ->> 'born' ILIKE '%ireland%' THEN 'Irlanda'
           WHEN datos_origen -> 'attributes' ->> 'born' ILIKE '%united states%' THEN 'Estados Unidos'
           WHEN datos_origen -> 'attributes' ->> 'born' ILIKE '%france%' THEN 'Francia'
           WHEN datos_origen -> 'attributes' ->> 'born' ILIKE '%germany%' THEN 'Alemania'
           WHEN datos_origen -> 'attributes' ->> 'born' ILIKE '%bulgaria%' THEN 'Bulgaria'
           WHEN datos_origen -> 'attributes' ->> 'born' ILIKE '%romania%' THEN 'Rumanía'
           WHEN datos_origen -> 'attributes' ->> 'born' ILIKE '%egypt%' THEN 'Egipto'
           ELSE pais_nacimiento
       END
 WHERE pais_nacimiento IS NULL
   AND (datos_origen -> 'attributes' ->> 'born') IS NOT NULL;

UPDATE personaje
   SET fecha_nacimiento = (regexp_match(
           datos_origen -> 'attributes' ->> 'born',
           '^(\d{1,2} [A-Za-z]+ \d{4})'
       ))[1]::date
 WHERE fecha_nacimiento IS NULL
   AND (datos_origen -> 'attributes' ->> 'born') ~ '^\d{1,2} [A-Za-z]+ \d{4}'
   AND anio_nacimiento IS NOT NULL;

-- La descripción desaparece: su contenido está en el perfil y en el XML.
ALTER TABLE personaje DROP COLUMN IF EXISTS descripcion;
