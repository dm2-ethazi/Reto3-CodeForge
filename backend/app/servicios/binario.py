"""Instantánea binaria versionada en MessagePack.

Se elige MessagePack y no ``pickle`` porque no ejecuta código al deserializar,
y no serialización Java porque ataría el formato a una plataforma. La cabecera
lleva versión de esquema y fecha para poder reconstruir y verificar.
"""

from __future__ import annotations

import json
from datetime import UTC, datetime

import msgpack

from app.modelos.dominio import Personaje

VERSION_ESQUEMA = 1


def _cuerpo(personaje: Personaje) -> dict[str, object]:
    # ``model_dump(by_alias=True)`` ya deja UUID y fechas como texto JSON.
    ficha = json.loads(personaje.model_dump_json(by_alias=True))
    # El JSON de origen no se publica en la API, pero sí viaja en la instantánea
    # para que el dato sea trazable de extremo a extremo.
    ficha["datosOrigen"] = personaje.datos_origen
    return ficha


def empaquetar(personaje: Personaje) -> bytes:
    """Instantánea de un personaje."""
    sobre = {
        "version": VERSION_ESQUEMA,
        "esquema": "anuario.personaje",
        "generadoEn": datetime.now(UTC).isoformat(),
        "personaje": _cuerpo(personaje),
    }
    return msgpack.packb(sobre, use_bin_type=True)


def empaquetar_catalogo(personajes: list[Personaje]) -> bytes:
    """Instantánea completa del catálogo, reconstruible desde SQL."""
    sobre = {
        "version": VERSION_ESQUEMA,
        "esquema": "anuario.catalogo",
        "generadoEn": datetime.now(UTC).isoformat(),
        "total": len(personajes),
        "personajes": [_cuerpo(personaje) for personaje in personajes],
    }
    return msgpack.packb(sobre, use_bin_type=True)


def desempaquetar(contenido: bytes) -> dict[str, object]:
    """Lectura simétrica, útil para verificar la instantánea en las pruebas."""
    return msgpack.unpackb(contenido, raw=False)
