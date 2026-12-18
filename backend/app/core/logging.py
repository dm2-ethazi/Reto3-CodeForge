"""Logs estructurados en JSON con identificador de traza.

El contrato (apartados 15.1 y 15.2) exige JSON en la salida estándar y en
``datos/logs/backend.log``, un ``traza_id`` que correlacione la petición
completa y la prohibición absoluta de registrar credenciales. Aquí se
resuelven las tres cosas: el formateador, el contexto de la traza y la
función de enmascarado que usa el middleware.
"""

from __future__ import annotations

import logging
import sys
from logging.handlers import TimedRotatingFileHandler
from pathlib import Path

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


def _fichero_rotado(fichero: Path) -> TimedRotatingFileHandler:
    """``backend.log`` rota a medianoche y guarda 30 días (contrato, apartado 10)."""
    fichero.parent.mkdir(parents=True, exist_ok=True)
    manejador = TimedRotatingFileHandler(fichero, when="midnight", backupCount=30, encoding="utf-8", delay=True)
    manejador.setFormatter(logging.Formatter("%(message)s"))
    manejador.set_name("anuario-fichero")
    return manejador


def configurar_logs(nivel: str = "INFO", fichero: Path | None = None) -> None:
    """Configura structlog: una línea JSON por evento en consola y en ``fichero``."""
    nivel_numerico = getattr(logging, nivel.upper(), logging.INFO)

    logging.basicConfig(format="%(message)s", stream=sys.stdout, level=nivel_numerico)
    raiz = logging.getLogger()
    raiz.setLevel(nivel_numerico)
    # Cada app (y cada test) trae su propio fichero: se cierra el anterior.
    for previo in [h for h in raiz.handlers if h.get_name() == "anuario-fichero"]:
        raiz.removeHandler(previo)
        previo.close()
    if fichero is not None:
        raiz.addHandler(_fichero_rotado(fichero))

    structlog.configure(
        processors=[
            structlog.contextvars.merge_contextvars,
            structlog.processors.add_log_level,
            structlog.processors.TimeStamper(fmt="iso", utc=True),
            structlog.processors.EventRenamer("evento"),
            structlog.processors.JSONRenderer(ensure_ascii=False),
        ],
        wrapper_class=structlog.make_filtering_bound_logger(nivel_numerico),
        logger_factory=structlog.stdlib.LoggerFactory(),
        cache_logger_on_first_use=True,
    )


def obtener_logger(nombre: str = "anuario") -> structlog.stdlib.BoundLogger:
    """Logger con nombre, listo para añadir campos de contexto."""
    return structlog.get_logger(nombre)


def fijar_traza(traza_id: str) -> None:
    """Propaga el identificador de traza a todos los logs de la petición."""
    structlog.contextvars.bind_contextvars(traza_id=traza_id)


def limpiar_traza() -> None:
    """Quita la traza del contexto al terminar la petición para que no se mezcle con la
    siguiente.
    """
    structlog.contextvars.clear_contextvars()
