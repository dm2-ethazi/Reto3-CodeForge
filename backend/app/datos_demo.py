"""Datos de ejemplo para desarrollo.

Con PostgreSQL la semilla entra por ``sql/03_semilla.sql``; sin SGBD, el
repositorio en memoria arranca vacío y la demo no tendría nada que enseñar. Son
los mismos seis personajes, con el mismo slug, para que ambos caminos coincidan.
"""

from __future__ import annotations

from app.modelos.dominio import Casa, Personaje, Varita


def personajes_demo() -> list[Personaje]:
    """Seis fichas de ejemplo para arrancar el repositorio en memoria sin PostgreSQL."""
    return [
        Personaje(
            slug="albus-dumbledore",
            nombre="Albus Dumbledore",
            casa=Casa.GRYFFINDOR,
            rol="Director",
            alias=["Dumbledore", "El director"],
            varita=Varita(madera="sauco", nucleo="pluma de fénix", longitud_cm=38.0),
            datos_origen={"slug": "albus-dumbledore", "house": "Gryffindor"},
        ),
        Personaje(
            slug="minerva-mcgonagall",
            nombre="Minerva McGonagall",
            casa=Casa.GRYFFINDOR,
            rol="Profesora de Transformaciones",
            alias=["McGonagall"],
            varita=Varita(madera="abeto", nucleo="cuerda de corazón de dragón", longitud_cm=34.0),
            datos_origen={"slug": "minerva-mcgonagall", "house": "Gryffindor"},
        ),
        Personaje(
            slug="severus-snape",
            nombre="Severus Snape",
            casa=Casa.SLYTHERIN,
            rol="Profesor de Pociones",
            alias=["Snape"],
            varita=Varita(madera="ciruelo", nucleo="cuerda de corazón de dragón", longitud_cm=33.0),
            datos_origen={"slug": "severus-snape", "house": "Slytherin"},
        ),
        Personaje(
            slug="luna-lovegood",
            nombre="Luna Lovegood",
            casa=Casa.RAVENCLAW,
            rol="Estudiante",
            alias=["Luna"],
            datos_origen={"slug": "luna-lovegood", "house": "Ravenclaw"},
        ),
        Personaje(
            slug="newt-scamander",
            nombre="Newt Scamander",
            casa=Casa.HUFFLEPUFF,
            rol="Magizoólogo",
            alias=["Newt"],
            datos_origen={"slug": "newt-scamander", "house": "Hufflepuff"},
        ),
        Personaje(
            slug="dobby",
            nombre="Dobby",
            casa=Casa.SIN_CASA,
            rol="Elfo doméstico",
            alias=[],
            datos_origen={"slug": "dobby", "house": None},
        ),
    ]
