"""Base XML nativa: consulta, documento y modificación persistente.

Las lecturas son públicas; la modificación y la consulta ad-hoc exigen rol de
administrador, porque la segunda puede costar cara en el servidor XML.
"""

from __future__ import annotations

from fastapi import APIRouter, Depends, Query, Response
from pydantic import BaseModel, Field

from app.contenedor import Contenedor
from app.deps import Sesion, contenedor, solo_admin

router = APIRouter(prefix="/xml", tags=["xml"])


class RolEntrada(BaseModel):
    """Nuevo rol que se escribe con XQuery Update en el documento."""

    rol: str = Field(min_length=1, max_length=40)


class ConsultaEntrada(BaseModel):
    """Expresión XQuery de solo lectura."""

    xquery: str = Field(min_length=1, max_length=4000)


@router.get(
    "/personajes",
    summary="Consulta XQuery del catálogo XML",
    response_class=Response,
    responses={200: {"content": {"application/xml": {}}}},
)
def listar(
    cont: Contenedor = Depends(contenedor),
    casa: str | None = Query(None, description="Filtro por casa"),
    q: str | None = Query(None, description="Búsqueda por nombre"),
) -> Response:
    return Response(
        content=cont.servicio_xml.listar(casa, q),
        media_type="application/xml; charset=utf-8",
    )


@router.get(
    "/personajes/{slug}",
    summary="Documento XML de un personaje",
    response_class=Response,
    responses={200: {"content": {"application/xml": {}}}},
)
def documento(slug: str, cont: Contenedor = Depends(contenedor)) -> Response:
    return Response(
        content=cont.servicio_xml.obtener(slug),
        media_type="application/xml; charset=utf-8",
    )


@router.put(
    "/personajes/{slug}",
    summary="Modificación persistente del rol en BaseX",
    response_class=Response,
    responses={200: {"content": {"application/xml": {}}}},
)
def modificar(
    slug: str,
    entrada: RolEntrada,
    cont: Contenedor = Depends(contenedor),
    _: Sesion = Depends(solo_admin),
) -> Response:
    return Response(
        content=cont.servicio_xml.modificar_rol(slug, entrada.rol),
        media_type="application/xml; charset=utf-8",
    )


@router.post(
    "/consulta",
    summary="XQuery de solo lectura con lista negra de actualizaciones",
    response_class=Response,
    responses={200: {"content": {"application/xml": {}}}},
)
def consulta(
    entrada: ConsultaEntrada,
    cont: Contenedor = Depends(contenedor),
    _: Sesion = Depends(solo_admin),
) -> Response:
    return Response(
        content=cont.servicio_xml.consulta_libre(entrada.xquery),
        media_type="application/xml; charset=utf-8",
    )
