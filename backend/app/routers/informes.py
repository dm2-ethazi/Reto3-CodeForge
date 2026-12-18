"""Datos para el informe PDF de JasperReports."""

from __future__ import annotations

from typing import Any

from fastapi import APIRouter, Depends

from app.contenedor import Contenedor
from app.deps import Sesion, contenedor, editor
from app.servicios.informes import generar_informe

router = APIRouter(tags=["informes"])


@router.get("/informes/anuario", summary="Datos agregados del informe del anuario")
def informe(
    cont: Contenedor = Depends(contenedor),
    _: Sesion = Depends(editor),
) -> dict[str, Any]:
    """``GET /informes/anuario`` (AUROR o ADMIN): datos agregados que el cliente pinta
    con JasperReports.
    """
    return generar_informe(cont.personajes)
