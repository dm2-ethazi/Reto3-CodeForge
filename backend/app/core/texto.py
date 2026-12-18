"""Utilidades de texto compartidas por servicios y repositorios.

Centralizar aquí la normalización evita que el slug, la búsqueda y los alias
usen criterios distintos en cada capa.
"""

from __future__ import annotations

import html
import re
import unicodedata
from collections.abc import Iterable

_ETIQUETAS = re.compile(r"<[^>]+>")
_ESPACIOS = re.compile(r"\s+")
_NO_ALFANUMERICO = re.compile(r"[^a-z0-9]+")


def sin_tildes(texto: str) -> str:
    """Quita diacríticos manteniendo la letra base (á -> a, ñ -> n)."""
    descompuesto = unicodedata.normalize("NFKD", texto)
    return "".join(caracter for caracter in descompuesto if not unicodedata.combining(caracter))


def normalizar_espacios(texto: str) -> str:
    """Recorta y colapsa los espacios repetidos."""
    return _ESPACIOS.sub(" ", texto).strip()


def normalizar_texto(texto: str) -> str:
    """Versión en minúsculas, sin tildes y con espacios simples para comparar."""
    return normalizar_espacios(sin_tildes(texto)).casefold()


def slugify(texto: str, maximo: int = 80) -> str:
    """Genera la clave natural estable: minúsculas, guiones y sin tildes."""
    base = _NO_ALFANUMERICO.sub("-", normalizar_texto(texto)).strip("-")
    if not base:
        base = "personaje"
    return base[:maximo].strip("-")


def normalizar_alias(alias: Iterable[str]) -> list[str]:
    """Recorta, colapsa y deduplica alias conservando el orden de llegada."""
    vistos: set[str] = set()
    limpios: list[str] = []
    for bruto in alias:
        if not isinstance(bruto, str):
            continue
        # PotterDB a veces entrega un único texto separado por comas.
        for parte in bruto.split(","):
            valor = normalizar_espacios(parte)
            clave = valor.casefold()
            if valor and clave not in vistos:
                vistos.add(clave)
                limpios.append(valor)
    return limpios


def limpiar_html(texto: str | None) -> str | None:
    """Quita etiquetas y decodifica entidades para no servir marcado al cliente."""
    if texto is None:
        return None
    limpio = normalizar_espacios(html.unescape(_ETIQUETAS.sub(" ", texto)))
    return limpio or None


def coincide(consulta: str, *campos: str | None) -> bool:
    """Búsqueda laxa: sin tildes, sin distinguir mayúsculas ni espacios sobrantes."""
    aguja = normalizar_texto(consulta)
    if not aguja:
        return True
    return any(aguja in normalizar_texto(campo) for campo in campos if campo)
