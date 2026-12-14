"""Conversiones del adaptador PostgreSQL, sin conexión real.

El módulo completo necesita el SGBD arrancado (y está excluido del umbral de
cobertura), pero su traducción de fila a modelo y su generación de WHERE sí son
puras y se prueban aquí.
"""

from __future__ import annotations

from datetime import UTC, datetime
from uuid import uuid4

from app.modelos.dominio import Casa, FiltroPersonajes
from app.repos.postgres import (
    ORDENES,
    _filtro_sql,
    _ubicacion_param,
    _varita_param,
    fila_a_personaje,
)


def _fila(**cambios: object) -> dict[str, object]:
    base: dict[str, object] = {
        "id": uuid4(),
        "slug": "albus-dumbledore",
        "nombre": "Albus Dumbledore",
        "casa": "Gryffindor",
        "rol": "Director",
        "alias": ["Dumbledore"],
        "varita_madera": "sauco",
        "varita_nucleo": "pluma de fénix",
        "varita_longitud": 38.0,
        "ubic_latitud": 51.5074,
        "ubic_longitud": -0.1278,
        "ubic_nombre": "King's Cross",
        "retrato_sha": "a" * 64,
        "video_sha": None,
        "autorretrato_sha": None,
        "descripcion": "Director de Hogwarts.",
        "datos_origen": {"slug": "albus-dumbledore"},
        "creado_en": datetime.now(UTC),
        "actualizado_en": datetime.now(UTC),
    }
    base.update(cambios)
    return base


def test_fila_completa_se_convierte_en_el_modelo() -> None:
    personaje = fila_a_personaje(_fila())

    assert personaje.casa is Casa.GRYFFINDOR
    assert personaje.varita is not None
    assert personaje.varita.madera == "sauco"
    assert personaje.ubicacion_muggle is not None
    assert personaje.ubicacion_muggle.nombre_lugar == "King's Cross"
    assert personaje.medios.retrato == "/media/" + "a" * 64
    assert personaje.medios.video is None
    assert personaje.datos_origen["slug"] == "albus-dumbledore"


def test_fila_sin_compuestos() -> None:
    personaje = fila_a_personaje(
        _fila(
            varita_madera=None,
            varita_nucleo=None,
            varita_longitud=None,
            ubic_latitud=None,
            ubic_longitud=None,
            ubic_nombre=None,
        )
    )

    assert personaje.varita is None
    assert personaje.ubicacion_muggle is None


def test_filtro_sql_enlaza_parametros_sin_interpolar() -> None:
    donde, valores = _filtro_sql(
        FiltroPersonajes(q="dobby", casa=Casa.SIN_CASA, rol="elfo", orden="nombre", pagina=1, tamano=10)
    )

    assert "NOT eliminado" in donde
    assert "casa = %s" in donde
    assert "rol ILIKE %s" in donde
    assert "unnest(alias)" in donde
    assert valores == [
        "Sin casa",
        "%elfo%",
        "%dobby%",
        "%dobby%",
        "%dobby%",
        "%dobby%",
    ]


def test_filtro_sql_sin_parametros() -> None:
    donde, valores = _filtro_sql(FiltroPersonajes())

    assert donde == "NOT eliminado"
    assert valores == []


def test_ordenes_admitidos_en_sql() -> None:
    assert "lower(nombre) DESC" in ORDENES["-nombre"]
    assert "actualizado_en DESC" in ORDENES["reciente"]


def test_parametros_de_tipos_compuestos() -> None:
    from app.modelos.dominio import UbicacionMuggle, Varita

    assert _varita_param(Varita()) is None
    assert _varita_param(None) is None
    assert _varita_param(Varita(madera="sauco")) == ("sauco", None, None)
    assert _ubicacion_param(UbicacionMuggle(latitud=1.5, longitud=-2.5, nombre_lugar="Sitio")) == (
        1.5,
        -2.5,
        "Sitio",
    )
    assert _ubicacion_param(None) is None
