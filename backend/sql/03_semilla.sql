-- Semilla mínima para poder arrancar y demostrar la API sin depender de la
-- importación externa. Son personajes reales de PotterDB; el slug es la clave
-- natural que comparten SQL, CSV, XML y binario.

INSERT INTO personaje (slug, nombre, casa, rol, alias, varita, descripcion, datos_origen)
VALUES
    (
        'albus-dumbledore',
        'Albus Dumbledore',
        'Gryffindor',
        'Director',
        ARRAY['Dumbledore', 'El director'],
        ROW('sauco', 'pluma de fénix', 38.0)::tipo_varita,
        'Director de Hogwarts y uno de los magos más influyentes de su época.',
        '{"slug": "albus-dumbledore", "name": "Albus Dumbledore", "house": "Gryffindor"}'::jsonb
    ),
    (
        'minerva-mcgonagall',
        'Minerva McGonagall',
        'Gryffindor',
        'Profesora de Transformaciones',
        ARRAY['McGonagall'],
        ROW('abeto', 'cuerda de corazón de dragón', 34.0)::tipo_varita,
        'Jefa de la casa Gryffindor y subdirectora del castillo.',
        '{"slug": "minerva-mcgonagall", "name": "Minerva McGonagall", "house": "Gryffindor"}'::jsonb
    ),
    (
        'severus-snape',
        'Severus Snape',
        'Slytherin',
        'Profesor de Pociones',
        ARRAY['Snape'],
        ROW('ciruelo', 'cuerda de corazón de dragón', 33.0)::tipo_varita,
        'Profesor de Pociones y jefe de la casa Slytherin.',
        '{"slug": "severus-snape", "name": "Severus Snape", "house": "Slytherin"}'::jsonb
    ),
    (
        'luna-lovegood',
        'Luna Lovegood',
        'Ravenclaw',
        'Estudiante',
        ARRAY['Luna'],
        NULL,
        'Estudiante de Ravenclaw conocida por su franqueza y su curiosidad.',
        '{"slug": "luna-lovegood", "name": "Luna Lovegood", "house": "Ravenclaw"}'::jsonb
    ),
    (
        'newt-scamander',
        'Newt Scamander',
        'Hufflepuff',
        'Magizoólogo',
        ARRAY['Newt'],
        NULL,
        'Magizoólogo autor de Animales fantásticos y dónde encontrarlos.',
        '{"slug": "newt-scamander", "name": "Newt Scamander", "house": "Hufflepuff"}'::jsonb
    ),
    (
        'dobby',
        'Dobby',
        'Sin casa',
        'Elfo doméstico',
        ARRAY[]::TEXT[],
        NULL,
        'Elfo doméstico libre que sirvió en Hogwarts.',
        '{"slug": "dobby", "name": "Dobby", "house": null}'::jsonb
    );
