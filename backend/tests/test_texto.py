"""Utilidades de normalización de texto."""

from __future__ import annotations

from app.core.texto import coincide, limpiar_html, normalizar_alias, slugify


def test_slug_quita_tildes_y_colapsa_espacios() -> None:
    assert slugify("Álbus   Dumbledore") == "albus-dumbledore"
    assert slugify("  ¡Nymphadora Tonks!  ") == "nymphadora-tonks"
    assert slugify("Tom Ryddle, Jr.") == "tom-ryddle-jr"


def test_slug_nunca_queda_vacio() -> None:
    assert slugify("!!!") == "personaje"


def test_slug_respeta_el_maximo() -> None:
    assert len(slugify("a" * 200, maximo=80)) == 80


def test_alias_se_dividen_por_coma_y_se_deduplican() -> None:
    assert normalizar_alias(["Snape", " snApe ", "Sev, Príncipe", ""]) == [
        "Snape",
        "Sev",
        "Príncipe",
    ]


def test_html_se_limpia_y_las_entidades_se_decodifican() -> None:
    assert limpiar_html("<b>Hola</b> &amp; adiós") == "Hola & adiós"
    assert limpiar_html("   ") is None
    assert limpiar_html(None) is None


def test_la_busqueda_ignora_tildes_y_mayusculas() -> None:
    assert coincide("MALFOY", "Draco Malfoy")
    assert coincide("principe", "El príncipe mestizo")
    assert coincide("", "cualquiera")
    assert not coincide("potter", "Draco Malfoy")
