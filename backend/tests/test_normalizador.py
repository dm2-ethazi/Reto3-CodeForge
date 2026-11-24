"""Reglas de normalización de PotterDB."""

from __future__ import annotations

from typing import Any

import pytest
from app.modelos.dominio import Casa
from app.servicios.normalizador import normalizar, normalizar_varita


def registro(**atributos: Any) -> dict[str, Any]:
    base = {"name": "Albus Dumbledore", "house": "Gryffindor", "slug": "albus-dumbledore"}
    base.update(atributos)
    return {"id": "x", "type": "character", "attributes": base}


def test_casa_desconocida_cae_en_sin_casa() -> None:
    personaje, motivo = normalizar(registro(house="Beauxbatons"))

    assert motivo is None
    assert personaje is not None
    assert personaje.casa is Casa.SIN_CASA


def test_casa_nula_cae_en_sin_casa() -> None:
    personaje, _ = normalizar(registro(house=None))

    assert personaje is not None
    assert personaje.casa is Casa.SIN_CASA


def test_alias_separados_por_coma() -> None:
    personaje, _ = normalizar(registro(alias_names=["Dumbledore", "El director, Albus"]))

    assert personaje is not None
    assert personaje.alias == ["Dumbledore", "El director", "Albus"]


def test_varita_sin_datos_utiles_es_nula() -> None:
    assert normalizar_varita([{"wood": "", "core": "", "length": ""}]) is None
    assert normalizar_varita("no es una lista") is None
    assert normalizar_varita([]) is None


def test_longitud_de_varita_se_parsea() -> None:
    personaje, _ = normalizar(
        registro(
            wands=[{"wood": "Sauco", "core": "Pluma de fénix", "length": "38 cm"}],
        )
    )

    assert personaje is not None
    assert personaje.varita is not None
    assert personaje.varita.longitud_cm == 38.0


def test_longitud_fuera_de_rango_se_descarta_pero_se_guarda_la_varita() -> None:
    varita = normalizar_varita([{"wood": "Sauco", "core": "Pluma de fénix", "length": "90"}])

    assert varita is not None
    assert varita.madera == "Sauco"
    assert varita.longitud_cm is None


def test_varita_con_solo_longitud_cuenta_como_util() -> None:
    personaje, _ = normalizar(registro(wands=[{"wood": "", "core": "", "length": "12.5"}]))

    assert personaje is not None
    assert personaje.varita is not None
    assert personaje.varita.longitud_cm == 12.5


def test_descripcion_compuesta_y_sin_html() -> None:
    personaje, _ = normalizar(
        registro(species="Humano", gender="Masculino", born="<b>1881</b>")
    )

    assert personaje is not None
    assert personaje.descripcion is not None
    assert "Especie: Humano" in personaje.descripcion
    assert "Nacimiento: 1881" in personaje.descripcion
    assert "<b>" not in personaje.descripcion


def test_sin_atributos_suficientes_se_descarta() -> None:
    assert normalizar({"id": "x"}) == (None, "registro sin atributos")
    assert normalizar({"attributes": {"name": "   "}}) == (None, "sin nombre")
    assert normalizar("texto")[1] == "registro no es un objeto"


def test_rol_sale_del_primer_cargo() -> None:
    personaje, _ = normalizar(registro(jobs=["Director", "Profesor"]))

    assert personaje is not None
    assert personaje.rol == "Director"


def test_slug_se_deriva_del_nombre_si_falta() -> None:
    personaje, _ = normalizar(registro(slug=None, name="Nymphadora Tonks"))

    assert personaje is not None
    assert personaje.slug == "nymphadora-tonks"


def test_el_registro_original_se_conserva() -> None:
    original = registro(house="Ravenclaw")
    personaje, _ = normalizar(original)

    assert personaje is not None
    assert personaje.datos_origen["attributes"]["house"] == "Ravenclaw"


@pytest.mark.parametrize(
    ("valor", "esperado"),
    [("9.5", 9.5), ("9,5", 9.5), (10, 10.0), (None, None)],
)
def test_longitudes_admitidas(valor: Any, esperado: float | None) -> None:
    varita = normalizar_varita([{"wood": "Roble", "core": "Unicornio", "length": valor}])

    assert varita is not None
    assert varita.longitud_cm == esperado
