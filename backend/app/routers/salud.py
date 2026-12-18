"""Estado del servicio.

``/health`` es público y lo usa el healthcheck de Docker Compose y el arranque de
los clientes. No toca la base de datos: informa de qué implementación está activa
y de si el validador de vídeo existe en el servidor.
"""

from __future__ import annotations

import shutil

from fastapi import APIRouter, Depends

from app.contenedor import Contenedor
from app.deps import contenedor

router = APIRouter(tags=["salud"])


@router.get("/health", summary="Estado, versión y dependencias")
def salud(cont: Contenedor = Depends(contenedor)) -> dict[str, object]:
    """``GET /health``: estado, versión, entorno y qué persistencia, base XML y ffprobe
    hay.
    """
    return {
        "estado": "ok",
        "version": cont.ajustes.version,
        "entorno": cont.ajustes.entorno,
        "dependencias": {
            "persistencia": "postgresql" if cont.ajustes.usa_postgres else "memoria",
            "xml": cont.almacen_xml.nombre,
            "ffprobe": shutil.which("ffprobe") is not None,
        },
    }
