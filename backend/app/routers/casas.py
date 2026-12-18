"""Casas del castillo con su recuento de personajes."""

from __future__ import annotations

from fastapi import APIRouter, Depends

from app.contenedor import Contenedor
from app.deps import contenedor
from app.servicios.casas import resumen_casas

router = APIRouter(tags=["casas"])


@router.get("/casas", summary="Listado de casas con recuento")
def casas(cont: Contenedor = Depends(contenedor)) -> dict[str, object]:
    """``GET /casas``: las casas con el número de fichas de cada una."""
    return {"casas": resumen_casas(cont.personajes)}
