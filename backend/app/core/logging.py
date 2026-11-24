"""Logs estructurados en JSON con identificador de traza.

El contrato (apartados 15.1 y 15.2) exige JSON en la salida estándar, un
``traza_id`` que correlacione la petición completa y la prohibición absoluta de
registrar credenciales. Aquí se resuelven las tres cosas: el formateador, el
contexto de la traza y la función de enmascarado que usa el middleware.
"""

from __future__ import annotations

import logging
import sys

import structlog

# Cabeceras y campos que nunca deben aparecer en un log.
CAMPOS_SENSIBLES = frozenset(
    {
        "authorization",
        "proxy-authorization",
        "cookie",
        "set-cookie",
        "x-api-key",
        "clave",
        "password",
        "token",
        "access_token",
        "jwt",
    }
)

MASCARA = "***"


def enmascarar(datos: dict[str, object]) -> dict[str, object]:
    """Devuelve una copia del diccionario con los campos sensibles enmascarados."""
    limpio: dict[str, object] = {}
    for clave, valor in datos.items():
        if clave.lower() in CAMPOS_SENSIBLES:
            limpio[clave] = MASCARA
        else:
            limpio[clave] = valor
    return limpio


def configurar_logs(nivel: str = "INFO") -> None:
    """Configura structlog para emitir una línea JSON por evento."""
    nivel_numerico = getattr(logging, nivel.upper(), logging.INFO)

    logging.basicConfig(format="%(message)s", stream=sys.stdout, level=nivel_numerico)

    structlog.configure(
        processors=[
            structlog.contextvars.merge_contextvars,
            structlog.processors.add_log_level,
            structlog.processors.TimeStamper(fmt="iso", utc=True),
            structlog.processors.EventRenamer("evento"),
            structlog.processors.JSONRenderer(ensure_ascii=False),
        ],
        wrapper_class=structlog.make_filtering_bound_logger(nivel_numerico),
        logger_factory=structlog.PrintLoggerFactory(file=sys.stdout),
        cache_logger_on_first_use=True,
    )


def obtener_logger(nombre: str = "anuario") -> structlog.stdlib.BoundLogger:
    """Logger con nombre, listo para añadir campos de contexto."""
    return structlog.get_logger(nombre)


def fijar_traza(traza_id: str) -> None:
    """Propaga el identificador de traza a todos los logs de la petición."""
    structlog.contextvars.bind_contextvars(traza_id=traza_id)


def limpiar_traza() -> None:
    structlog.contextvars.clear_contextvars()
