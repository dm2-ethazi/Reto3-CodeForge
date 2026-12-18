"""Base XML nativa: ficha editorial, reindexado y consulta.

La lectura es pública; la edición editorial, el reindexado y la consulta ad-hoc
exigen rol de administrador. La identidad del documento es un espejo de solo
lectura: la escribe la fusión desde PostgreSQL, nunca el cliente.
"""

from __future__ import annotations

from typing import Any

from fastapi import APIRouter, Depends, Query, Request, Response
from pydantic import BaseModel, Field

from app.contenedor import Contenedor
from app.deps import Sesion, contenedor, solo_admin
from app.modelos.dominio import Casa, EditorialEntrada

router = APIRouter(prefix="/xml", tags=["xml"])
router_alias = APIRouter(prefix="/xml", include_in_schema=False)


class ConsultaEntrada(BaseModel):
    """Expresión XQuery de solo lectura."""

    xquery: str = Field(min_length=1, max_length=4000)


class ReindexarEntrada(BaseModel):
    """Filtro opcional del reindexado: una casa concreta o todo el catálogo."""

    casa: Casa | None = None


class ValidarEntrada(BaseModel):
    """Documento XML que se valida contra el XSD sin guardarlo."""

    xml: str = Field(min_length=1, max_length=200_000)


def listar(
    cont: Contenedor = Depends(contenedor),
    casa: str | None = Query(None, description="Filtro por casa"),
    q: str | None = Query(None, description="Búsqueda por nombre"),
) -> Response:
    """``GET /xml/characters``: XQuery sobre BaseX filtrando por casa y nombre."""
    return Response(
        content=cont.servicio_xml.listar(casa, q),
        media_type="application/xml; charset=utf-8",
    )


def documento(slug: str, cont: Contenedor = Depends(contenedor)) -> Response:
    """``GET /xml/characters/{slug}``: documento XML del personaje con su ``ETag``."""
    from app.servicios.xml_anuario import etag

    contenido = cont.servicio_xml.obtener(slug)
    return Response(
        content=contenido,
        media_type="application/xml; charset=utf-8",
        headers={"ETag": etag(contenido)},
    )


def modificar(
    slug: str,
    entrada: EditorialEntrada,
    request: Request,
    cont: Contenedor = Depends(contenedor),
    sesion: Sesion = Depends(solo_admin),
) -> Response:
    """``PUT /xml/characters/{slug}`` (ADMIN): guarda el bloque editorial validado
    contra el XSD, con ``If-Match``.
    """
    personaje = cont.servicio_personajes.obtener_por_slug(slug)
    contenido, etiqueta = cont.servicio_xml.actualizar_editorial(
        personaje,
        entrada,
        usuario=sesion.correo,
        if_match=request.headers.get("if-match"),
    )
    return Response(
        content=contenido,
        media_type="application/xml; charset=utf-8",
        headers={"ETag": etiqueta},
    )


def reindexar(
    entrada: ReindexarEntrada,
    cont: Contenedor = Depends(contenedor),
    _: Sesion = Depends(solo_admin),
) -> dict[str, Any]:
    """``POST /xml/reindexar`` (ADMIN): crea los documentos que falten y fusiona la
    identidad.
    """
    personajes = cont.servicio_personajes.todos_con_filtro(casa=entrada.casa)
    return cont.servicio_xml.reindexar(personajes)


def validar(
    entrada: ValidarEntrada,
    cont: Contenedor = Depends(contenedor),
    _: Sesion = Depends(solo_admin),
) -> dict[str, Any]:
    """``POST /xml/validar`` (ADMIN): valida un documento contra ``anuario.xsd``."""
    cont.servicio_xml.validar(entrada.xml)
    return {"valido": True, "esquema": "anuario.xsd"}


def consulta(
    entrada: ConsultaEntrada,
    cont: Contenedor = Depends(contenedor),
    _: Sesion = Depends(solo_admin),
) -> Response:
    """``POST /xml/consulta`` (ADMIN): XQuery libre de solo lectura sobre BaseX."""
    return Response(
        content=cont.servicio_xml.consulta_libre(entrada.xquery),
        media_type="application/xml; charset=utf-8",
    )


router.add_api_route("/characters", listar, methods=["GET"], summary="Consulta XQuery del catálogo XML")
router.add_api_route("/characters/{slug}", documento, methods=["GET"], summary="Documento XML de un personaje")
router.add_api_route("/characters/{slug}", modificar, methods=["PUT"], summary="Edición del bloque editorial")
router.add_api_route("/reindexar", reindexar, methods=["POST"], summary="Crea documentos que falten y fusiona la identidad")
router.add_api_route("/validar", validar, methods=["POST"], summary="Valida un documento contra el XSD")
router.add_api_route("/consulta", consulta, methods=["POST"], summary="XQuery de solo lectura con lista negra")

# Alias de la versión anterior (mismas operaciones, rutas en castellano).
router_alias.add_api_route("/personajes", listar, methods=["GET"])
router_alias.add_api_route("/personajes/{slug}", documento, methods=["GET"])
router_alias.add_api_route("/personajes/{slug}", modificar, methods=["PUT"])
router_alias.add_api_route("/reindexar", reindexar, methods=["POST"])
router_alias.add_api_route("/validar", validar, methods=["POST"])
router_alias.add_api_route("/consulta", consulta, methods=["POST"])
