"""Importación externa y carga del CSV revisado.

La importación de PotterDB es puntual (contrato 4.2): se pide un slug o una
búsqueda acotada, nunca un volcado. Si ya existe la ficha, la misma llamada la
reimporta respetando lo editado, salvo ``forzarOrigen``.
"""

from __future__ import annotations

from typing import Any

from fastapi import APIRouter, Depends, File, UploadFile

from app.contenedor import Contenedor
from app.deps import Sesion, contenedor, solo_admin
from app.modelos.dominio import ImportacionResultado, ImportacionSolicitud

router = APIRouter(prefix="/import", tags=["importación"])
router_alias = APIRouter(prefix="/importacion", include_in_schema=False)


def importar_potterdb(
    solicitud: ImportacionSolicitud,
    cont: Contenedor = Depends(contenedor),
    _: Sesion = Depends(solo_admin),
) -> ImportacionResultado:
    """``POST /import/potterdb`` (ADMIN): relleno puntual desde PotterDB por slug o
    búsqueda.
    """
    return cont.servicio_importacion.importar(solicitud)


def importar_csv(
    archivo: UploadFile = File(..., description="CSV exportado y corregido"),
    cont: Contenedor = Depends(contenedor),
    _: Sesion = Depends(solo_admin),
) -> dict[str, Any]:
    """``POST /import/csv`` (ADMIN): carga un CSV corregido con UPSERT por slug."""
    contenido = archivo.file.read().decode("utf-8", errors="replace")
    return cont.servicio_csv.importar(contenido)


router.add_api_route(
    "/potterdb",
    importar_potterdb,
    methods=["POST"],
    response_model=ImportacionResultado,
    summary="Rellena o reimporta una ficha desde PotterDB",
)
router.add_api_route("/csv", importar_csv, methods=["POST"], summary="Carga el CSV revisado")

router_alias.add_api_route(
    "/potterdb",
    importar_potterdb,
    methods=["POST"],
    response_model=ImportacionResultado,
)
router_alias.add_api_route("/csv", importar_csv, methods=["POST"])
