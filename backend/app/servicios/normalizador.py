"""Normalización de PotterDB al modelo canónico.

Las reglas son explícitas y están probadas una a una (contrato 6.2): no se
propagan nulos, la casa desconocida cae en ``SinCasa``, los alias se dividen y
deduplican, una varita sin datos útiles se guarda como ``NULL``, la longitud se
parsea a decimal y el HTML se limpia.
"""

from __future__ import annotations

import re
from typing import Any

from app.core.texto import limpiar_html, normalizar_alias, slugify
from app.modelos.dominio import Casa, Personaje, Varita

_NUMERO = re.compile(r"(\d+(?:[.,]\d+)?)")
_CASAS = {casa.value.casefold(): casa for casa in Casa}


def _texto(valor: object) -> str | None:
    if not isinstance(valor, str):
        return None
    limpio = limpiar_html(valor)
    return limpio or None


def _primero(valor: object) -> str | None:
    """Primer elemento útil de una lista de textos (``jobs``, ``titles``...)."""
    if isinstance(valor, str):
        return _texto(valor)
    if isinstance(valor, list):
        for elemento in valor:
            texto = _texto(elemento)
            if texto:
                return texto
    return None


def _longitud(valor: object) -> float | None:
    if isinstance(valor, int | float):
        numero = float(valor)
    elif isinstance(valor, str):
        encontrado = _NUMERO.search(valor.replace(",", "."))
        if not encontrado:
            return None
        numero = float(encontrado.group(1))
    else:
        return None
    if 0 < numero <= 50:
        return round(numero, 1)
    return None


def normalizar_varita(wands: object) -> Varita | None:
    """Convierte la primera varita con datos útiles; si no hay, devuelve ``None``."""
    if not isinstance(wands, list):
        return None
    for candidata in wands:
        if not isinstance(candidata, dict):
            continue
        varita = Varita(
            madera=_texto(candidata.get("wood")),
            nucleo=_texto(candidata.get("core")),
            longitud_cm=_longitud(candidata.get("length")),
        )
        if varita.util():
            return varita
    return None


def _descripcion(atributos: dict[str, Any]) -> str | None:
    """Compone una descripción legible con los campos que sí trae PotterDB."""
    etiquetas = (
        ("species", "Especie"),
        ("gender", "Género"),
        ("blood_status", "Linaje"),
        ("born", "Nacimiento"),
        ("died", "Fallecimiento"),
        ("patronus", "Patronus"),
        ("animagus", "Animago"),
    )
    partes: list[str] = []
    for clave, etiqueta in etiquetas:
        valor = _texto(atributos.get(clave))
        if valor:
            partes.append(f"{etiqueta}: {valor}")
    if not partes:
        return None
    return ". ".join(partes)[:1000]


def normalizar(registro: dict[str, Any]) -> tuple[Personaje | None, str | None]:
    """Devuelve el personaje canónico o el motivo por el que se descarta."""
    if not isinstance(registro, dict):
        return None, "registro no es un objeto"
    atributos = registro.get("attributes")
    if not isinstance(atributos, dict):
        return None, "registro sin atributos"

    nombre = _texto(atributos.get("name"))
    if not nombre:
        return None, "sin nombre"

    slug_origen = _texto(atributos.get("slug"))
    slug = slugify(slug_origen or nombre)
    casa = _CASAS.get(str(atributos.get("house") or "").strip().casefold(), Casa.SIN_CASA)
    alias = normalizar_alias(
        [valor for valor in atributos.get("alias_names") or [] if isinstance(valor, str)]
    )
    rol = _primero(atributos.get("jobs")) or _primero(atributos.get("titles"))

    personaje = Personaje(
        slug=slug,
        nombre=nombre,
        casa=casa,
        rol=rol[:40] if rol else None,
        alias=alias,
        varita=normalizar_varita(atributos.get("wands")),
        descripcion=_descripcion(atributos),
        datos_origen=registro,
    )
    return personaje, None
