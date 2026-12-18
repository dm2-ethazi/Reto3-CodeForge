"""Sobre binario versionado en MessagePack estándar.

El contrato 4.5 fija el contenido: ``version``, ``generadoEn``, ``total``,
``personajes`` y ``sha256``. No hay formato propio ni códec a medida: los tres
clientes leen el mapa con librerías oficiales y comprueban la huella antes de
sustituir su caché local.
"""

from __future__ import annotations

import hashlib
import json
from datetime import UTC, datetime

import msgpack

from app.modelos.dominio import Personaje

VERSION_ESQUEMA = 1


def _ficha(personaje: Personaje) -> dict[str, object]:
    # ``model_dump_json(by_alias=True)`` deja UUID y fechas como texto JSON.
    """La ficha como diccionario JSON (UUID y fechas en texto) para meterla en
    MessagePack.
    """
    return json.loads(personaje.model_dump_json(by_alias=True))


def empaquetar_catalogo(
    personajes: list[Personaje], generado_en: datetime | None = None
) -> bytes:
    """Sobre del catálogo; el ``sha256`` cubre todo menos él mismo.

    ``generadoEn`` es la fecha del dato más reciente (no la del reloj), de modo
    que dos peticiones sin cambios producen el mismo fichero y el mismo ETag.
    """
    cuerpo = {
        "version": VERSION_ESQUEMA,
        "generadoEn": (generado_en or datetime.now(UTC)).isoformat(),
        "total": len(personajes),
        "personajes": [_ficha(personaje) for personaje in personajes],
    }
    huella = hashlib.sha256(msgpack.packb(cuerpo, use_bin_type=True)).hexdigest()
    return msgpack.packb({**cuerpo, "sha256": huella}, use_bin_type=True)


def desempaquetar(contenido: bytes) -> dict[str, object]:
    """Lectura simétrica, útil para verificar el sobre en las pruebas."""
    return msgpack.unpackb(contenido, raw=False)


def huella(contenido: bytes) -> str:
    """SHA-256 del sobre completo, que se usa como ETag."""
    return hashlib.sha256(contenido).hexdigest()
