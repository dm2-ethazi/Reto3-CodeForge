"""Importación externa y carga del CSV revisado.

La importación de PotterDB se lanza en segundo plano (contrato 6.1): la respuesta
202 devuelve el identificador y el cliente consulta su estado. El trabajo guarda
checkpoint por página, así que un fallo de red no obliga a empezar de cero.
"""

from __future__ import annotations

from typing import Any
from uuid import UUID

from fastapi import APIRouter, BackgroundTasks, Depends, File, UploadFile, status

from app.contenedor import Contenedor
from app.deps import Sesion, contenedor, solo_admin
from app.modelos.dominio import Importacion

router = APIRouter(prefix="/importacion", tags=["importación"])


@router.post(
    "/potterdb",
    response_model=Importacion,
    status_code=status.HTTP_202_ACCEPTED,
    summary="Lanza la importación de PotterDB y devuelve su identificador",
)
def lanzar(
    tareas: BackgroundTasks,
    cont: Contenedor = Depends(contenedor),
    _: Sesion = Depends(solo_admin),
) -> Importacion:
    trabajo = cont.servicio_importacion.lanzar()
    tareas.add_task(cont.servicio_importacion.ejecutar, trabajo.id)
    return trabajo


@router.get(
    "/{importacion_id}",
    response_model=Importacion,
    summary="Estado, páginas, registros y descartes de una importación",
)
def estado(
    importacion_id: UUID,
    cont: Contenedor = Depends(contenedor),
    _: Sesion = Depends(solo_admin),
) -> Importacion:
    return cont.servicio_importacion.estado(importacion_id)


@router.post("/csv", summary="Carga el CSV revisado y aplica las correcciones")
def importar_csv(
    archivo: UploadFile = File(..., description="CSV exportado y corregido"),
    cont: Contenedor = Depends(contenedor),
    _: Sesion = Depends(solo_admin),
) -> dict[str, Any]:
    contenido = archivo.file.read().decode("utf-8", errors="replace")
    return cont.servicio_csv.importar(contenido)
