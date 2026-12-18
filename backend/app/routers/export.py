"""Exportación del catálogo a CSV."""

from __future__ import annotations

from fastapi import APIRouter, Depends, Query, Response

from app.contenedor import Contenedor
from app.deps import Sesion, contenedor, editor
from app.modelos.dominio import Casa

router = APIRouter(tags=["exportación"])


@router.get(
    "/export/csv",
    summary="Exportación CSV con los filtros activos",
    response_class=Response,
    responses={200: {"content": {"text/csv": {}}}},
)
def exportar(
    cont: Contenedor = Depends(contenedor),
    _: Sesion = Depends(editor),
    q: str | None = Query(None, description="Búsqueda por nombre, alias y descripción"),
    casa: Casa | None = Query(None, description="Filtro por casa"),
    rol: str | None = Query(None, description="Filtro por rol"),
    orden: str = Query("nombre", description="nombre, -nombre, casa, -casa, actualizado, reciente"),
) -> Response:
    """``GET /export/csv`` (AUROR o ADMIN): CSV del catálogo con los mismos filtros del
    listado.
    """
    contenido = cont.servicio_csv.exportar(q=q, casa=casa, rol=rol, orden=orden)
    return Response(
        content=contenido,
        media_type="text/csv; charset=utf-8",
        headers={"Content-Disposition": 'attachment; filename="anuario.csv"'},
    )
