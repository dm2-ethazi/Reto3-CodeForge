-- Tipos y dominio del modelo objeto-relacional (contrato, apartado 9.2).
-- Se ejecuta antes que 02_esquema.sql en el initdb del contenedor.

CREATE TYPE tipo_varita AS (
    madera      VARCHAR(40),
    nucleo      VARCHAR(60),
    longitud_cm NUMERIC(4, 1)
);

-- Tipo compuesto exigido por el pliego para la geolocalización muggle.
CREATE TYPE tipo_ubicacion AS (
    latitud      NUMERIC(9, 6),
    longitud     NUMERIC(9, 6),
    nombre_lugar VARCHAR(100)
);

-- Dominio con lista cerrada: el SGBD rechaza cualquier casa inventada.
CREATE DOMAIN casa_hogwarts AS VARCHAR(20)
    CHECK (VALUE IN ('Gryffindor', 'Slytherin', 'Ravenclaw', 'Hufflepuff', 'Sin casa'));
