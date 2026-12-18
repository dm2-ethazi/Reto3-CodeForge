"""Consulta de los últimos logs técnicos del backend."""

from __future__ import annotations

import json
from collections import deque
from typing import Any

from fastapi import APIRouter, Depends, Query

from app.contenedor import Contenedor
from app.deps import Sesion, contenedor, solo_admin

router = APIRouter(tags=["logs"])


@router.get("/logs", summary="Últimas entradas del log del backend")
def ultimos_logs(
    cont: Contenedor = Depends(contenedor),
    _: Sesion = Depends(solo_admin),
    limite: int = Query(200, ge=1, le=200, description="Número de entradas, de la más antigua a la más reciente"),
) -> list[dict[str, Any]]:
    """``GET /logs`` (solo ADMIN): las últimas ``limite`` líneas de ``backend.log``.

    El fichero ya se escribe con las credenciales enmascaradas; aquí solo se lee.
    """
    fichero = cont.ajustes.logs_fichero
    if not fichero.exists():
        return []
    with fichero.open(encoding="utf-8", errors="replace") as lineas:
        ultimas = deque(lineas, maxlen=limite)
    entradas: list[dict[str, Any]] = []
    for linea in ultimas:
        try:
            entrada = json.loads(linea)
        except json.JSONDecodeError:
            continue  # líneas sueltas que no salen de structlog
        if isinstance(entrada, dict):
            entradas.append(entrada)
    return entradas
