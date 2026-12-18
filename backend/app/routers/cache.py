"""Caché binaria sin conexión: sobre y estado.

Es pública (la consume cualquier cliente) y no escribe nada salvo el fichero de
``datos/exportaciones``. El ETag permite que los tres clientes comparen sin
descargar el sobre entero.
"""

from __future__ import annotations

from fastapi import APIRouter, Depends, Request, Response

from app.contenedor import Contenedor
from app.deps import contenedor
from app.modelos.dominio import CacheEstado

router = APIRouter(prefix="/cache", tags=["caché"])


@router.get(
    "/anu",
    summary="Sobre MessagePack del catálogo para consultar sin conexión",
    response_class=Response,
    responses={200: {"content": {"application/octet-stream": {}}}},
)
def sobre(request: Request, cont: Contenedor = Depends(contenedor)) -> Response:
    """``GET /cache/anu``: sobre MessagePack del catálogo con ``ETag``; responde 304 si
    el cliente ya lo tiene.
    """
    contenido, estado = cont.servicio_cache.construir()
    etiqueta = cont.servicio_cache.etag(contenido)
    if request.headers.get("if-none-match") == etiqueta:
        return Response(status_code=304, headers={"ETag": etiqueta})
    return Response(
        content=contenido,
        media_type="application/octet-stream",
        headers={
            "ETag": etiqueta,
            "Content-Disposition": 'attachment; filename="anuario.anu"',
            "X-Anuario-Sha256": estado.sha256,
        },
    )


@router.get(
    "/anu/estado",
    response_model=CacheEstado,
    summary="Versión, fecha, total y huella del sobre actual",
)
def estado(cont: Contenedor = Depends(contenedor)) -> CacheEstado:
    """``GET /cache/anu/estado``: versión, fecha, total y SHA-256 para decidir si hay
    que descargar.
    """
    _, resumen = cont.servicio_cache.construir()
    return resumen
