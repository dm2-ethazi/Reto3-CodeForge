"""Catálogo de personajes y operaciones sobre la ficha.

Las rutas canónicas son las del contrato entregado (``/characters``); las
castellanas se mantienen como alias ocultos para no romper a quien ya las use.
El router traduce HTTP a casos de uso: valida, delega y serializa.
"""

from __future__ import annotations

from uuid import UUID

from fastapi import APIRouter, Depends, File, Query, Response, UploadFile, status

from app.contenedor import Contenedor
from app.deps import Sesion, contenedor, editor, solo_admin
from app.modelos.dominio import (
    Casa,
    Pagina,
    Personaje,
    PersonajeAlta,
    PersonajeParche,
    UbicacionEntrada,
)

router = APIRouter(prefix="/characters", tags=["personajes"])
router_alias = APIRouter(prefix="/personajes", tags=["personajes"], include_in_schema=False)


def listar(
    cont: Contenedor = Depends(contenedor),
    q: str | None = Query(None, description="Busca en nombre, alias y descripción"),
    casa: Casa | None = Query(None, description="Filtro por casa"),
    rol: str | None = Query(None, description="Filtro por rol"),
    orden: str = Query("nombre", description="nombre, -nombre, casa, -casa, actualizado, reciente"),
    page: int = Query(1, ge=1, description="Página, desde 1"),
    tamano: int = Query(20, ge=1, le=100, description="Elementos por página (máximo 100)"),
) -> Pagina:
    """``GET /characters``: página de fichas con búsqueda, filtros por casa y rol, y
    orden.
    """
    return cont.servicio_personajes.listar(
        q=q, casa=casa, rol=rol, orden=orden, pagina=page, tamano=tamano
    )


def detalle(personaje_id: UUID, cont: Contenedor = Depends(contenedor)) -> Personaje:
    """``GET /characters/{id}``: ficha completa."""
    return cont.servicio_personajes.obtener(personaje_id)


def crear(
    alta: PersonajeAlta,
    respuesta: Response,
    cont: Contenedor = Depends(contenedor),
    _: Sesion = Depends(editor),
) -> Personaje:
    """``POST /characters`` (AUROR o ADMIN): alta de ficha; devuelve 201 con
    ``Location``.
    """
    creado = cont.servicio_personajes.crear(alta)
    respuesta.headers["Location"] = f"/api/v1/characters/{creado.id}"
    return creado


def modificar(
    personaje_id: UUID,
    parche: PersonajeParche,
    cont: Contenedor = Depends(contenedor),
    _: Sesion = Depends(editor),
) -> Personaje:
    """``PATCH /characters/{id}`` (AUROR o ADMIN): cambia solo los campos enviados."""
    return cont.servicio_personajes.actualizar(personaje_id, parche)


def eliminar(
    personaje_id: UUID,
    cont: Contenedor = Depends(contenedor),
    _: Sesion = Depends(solo_admin),
) -> Response:
    """``DELETE /characters/{id}`` (ADMIN): baja lógica; 204 sin cuerpo."""
    cont.servicio_personajes.eliminar(personaje_id)
    return Response(status_code=status.HTTP_204_NO_CONTENT)


def ubicacion(
    personaje_id: UUID,
    entrada: UbicacionEntrada,
    cont: Contenedor = Depends(contenedor),
    _: Sesion = Depends(editor),
) -> Personaje:
    """``PUT /characters/{id}/ubicacion`` (AUROR o ADMIN): lugar muggle favorito con
    coordenadas GPS.
    """
    return cont.servicio_personajes.guardar_ubicacion(personaje_id, entrada)


def autorretrato(
    personaje_id: UUID,
    archivo: UploadFile = File(..., description="JPEG, PNG o WebP de hasta 5 MB"),
    cont: Contenedor = Depends(contenedor),
    _: Sesion = Depends(editor),
) -> Personaje:
    """``POST /characters/{id}/imagen`` (AUROR o ADMIN): sube el autorretrato y devuelve
    la ficha.
    """
    return cont.servicio_medios.guardar_autorretrato(
        personaje_id, archivo.file.read(), archivo.content_type
    )


def video(
    personaje_id: UUID,
    archivo: UploadFile = File(..., description="MP4 de hasta 80 MB y 60 s"),
    cont: Contenedor = Depends(contenedor),
    _: Sesion = Depends(editor),
) -> Personaje:
    """``POST /characters/{id}/video`` (AUROR o ADMIN): sube el vídeo de presentación
    (60 s como máximo).
    """
    return cont.servicio_medios.guardar_video(
        personaje_id, archivo.file.read(), archivo.content_type
    )


# --- Rutas canónicas del contrato -----------------------------------------
router.add_api_route("", listar, methods=["GET"], response_model=Pagina, summary="Listado con búsqueda, filtros y paginación")
router.add_api_route("/{personaje_id}", detalle, methods=["GET"], response_model=Personaje, summary="Detalle de la ficha")
router.add_api_route("", crear, methods=["POST"], response_model=Personaje, status_code=status.HTTP_201_CREATED, summary="Alta de personaje")
router.add_api_route("/{personaje_id}", modificar, methods=["PATCH"], response_model=Personaje, summary="Modificación parcial")
router.add_api_route("/{personaje_id}", eliminar, methods=["DELETE"], status_code=status.HTTP_204_NO_CONTENT, summary="Baja lógica y liberación de medios")
router.add_api_route("/{personaje_id}/ubicacion", ubicacion, methods=["PUT"], response_model=Personaje, summary="Coordenadas y nombre del lugar favorito")
router.add_api_route("/{personaje_id}/imagen", autorretrato, methods=["POST"], response_model=Personaje, status_code=status.HTTP_201_CREATED, summary="Subida del autorretrato muggle")
router.add_api_route("/{personaje_id}/video", video, methods=["POST"], response_model=Personaje, status_code=status.HTTP_201_CREATED, summary="Vídeo de presentación de 60 s como máximo")


# --- Alias en castellano de la versión anterior ----------------------------
router_alias.add_api_route("", listar, methods=["GET"], response_model=Pagina)
router_alias.add_api_route("/{personaje_id}", detalle, methods=["GET"], response_model=Personaje)
router_alias.add_api_route("", crear, methods=["POST"], response_model=Personaje, status_code=status.HTTP_201_CREATED)
router_alias.add_api_route("/{personaje_id}", modificar, methods=["PATCH"], response_model=Personaje)
router_alias.add_api_route("/{personaje_id}", eliminar, methods=["DELETE"], status_code=status.HTTP_204_NO_CONTENT)
router_alias.add_api_route("/{personaje_id}/ubicacion-muggle", ubicacion, methods=["PUT"], response_model=Personaje)
router_alias.add_api_route("/{personaje_id}/autorretrato", autorretrato, methods=["POST"], response_model=Personaje, status_code=status.HTTP_201_CREATED)
router_alias.add_api_route("/{personaje_id}/video", video, methods=["POST"], response_model=Personaje, status_code=status.HTTP_201_CREATED)
