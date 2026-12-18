-- Semilla mínima para poder arrancar y demostrar la API sin depender de la
-- importación externa. Son personajes reales de PotterDB; el slug es la clave
-- natural que comparten SQL, CSV, XML y binario.
--
-- La descripción ya no se guarda: las curiosidades viven en el bloque editorial
-- del XML y el perfil tiene una columna por dato.

INSERT INTO personaje (
    slug, nombre, casa, rol, anio_nacimiento, fecha_nacimiento,
    lugar_nacimiento, pais_nacimiento, alias, varita, especie, genero, linaje,
    datos_origen
)
VALUES
    (
        'albus-dumbledore',
        'Albus Dumbledore',
        'Gryffindor',
        'Director',
        1881,
        '1881-08-30',
        'Mould-on-the-Wold',
        'Reino Unido',
        ARRAY['Dumbledore', 'El director'],
        ROW('sauco', 'pluma de fénix', 38.0)::tipo_varita,
        'Humano',
        'Masculino',
        'Mestizo',
        '{"slug": "albus-dumbledore", "name": "Albus Dumbledore", "house": "Gryffindor"}'::jsonb
    ),
    (
        'minerva-mcgonagall',
        'Minerva McGonagall',
        'Gryffindor',
        'Profesora de Transformaciones',
        1935,
        '1935-10-04',
        'Caithness',
        'Reino Unido',
        ARRAY['McGonagall'],
        ROW('abeto', 'cuerda de corazón de dragón', 34.0)::tipo_varita,
        'Humano',
        'Femenino',
        'Mestizo',
        '{"slug": "minerva-mcgonagall", "name": "Minerva McGonagall", "house": "Gryffindor"}'::jsonb
    ),
    (
        'severus-snape',
        'Severus Snape',
        'Slytherin',
        'Profesor de Pociones',
        1960,
        '1960-01-09',
        'Spinner''s End',
        'Reino Unido',
        ARRAY['Snape'],
        ROW('ciruelo', 'cuerda de corazón de dragón', 33.0)::tipo_varita,
        'Humano',
        'Masculino',
        'Mestizo',
        '{"slug": "severus-snape", "name": "Severus Snape", "house": "Slytherin"}'::jsonb
    ),
    (
        'luna-lovegood',
        'Luna Lovegood',
        'Ravenclaw',
        'Estudiante',
        1981,
        '1981-02-13',
        NULL,
        'Reino Unido',
        ARRAY['Luna'],
        NULL,
        'Humano',
        'Femenino',
        'Sangre pura',
        '{"slug": "luna-lovegood", "name": "Luna Lovegood", "house": "Ravenclaw"}'::jsonb
    ),
    (
        'newt-scamander',
        'Newt Scamander',
        'Hufflepuff',
        'Magizoólogo',
        1897,
        '1897-02-24',
        NULL,
        'Reino Unido',
        ARRAY['Newt'],
        NULL,
        'Humano',
        'Masculino',
        'Mestizo',
        '{"slug": "newt-scamander", "name": "Newt Scamander", "house": "Hufflepuff"}'::jsonb
    ),
    (
        'dobby',
        'Dobby',
        'Sin casa',
        'Elfo doméstico',
        NULL,
        NULL,
        NULL,
        NULL,
        ARRAY[]::TEXT[],
        NULL,
        'Elfo doméstico',
        'Masculino',
        NULL,
        '{"slug": "dobby", "name": "Dobby", "house": null}'::jsonb
    );
