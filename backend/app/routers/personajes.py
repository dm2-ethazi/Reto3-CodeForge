"""Catálogo de personajes y operaciones sobre la ficha.

El router traduce HTTP a casos de uso: valida parámetros, delega en el servicio y
serializa. No construye SQL ni decide reglas de negocio.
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
from app.servicios.binario import empaquetar

router = APIRouter(prefix="/personajes", tags=["personajes"])


@router.get("", response_model=Pagina, summary="Listado con búsqueda, filtros y paginación")
def listar(
    cont: Contenedor = Depends(contenedor),
    q: str | None = Query(None, description="Busca en nombre, alias y descripción"),
    casa: Casa | None = Query(None, description="Filtro por casa"),
    rol: str | None = Query(None, description="Filtro por rol"),
    orden: str = Query("nombre", description="nombre, -nombre, casa, -casa, actualizado, reciente"),
    page: int = Query(1, ge=1, description="Página, desde 1"),
    tamano: int = Query(20, ge=1, le=100, description="Elementos por página (máximo 100)"),
) -> Pagina:
    return cont.servicio_personajes.listar(
        q=q, casa=casa, rol=rol, orden=orden, pagina=page, tamano=tamano
    )


@router.get("/{personaje_id}", response_model=Personaje, summary="Detalle de la ficha")
def detalle(personaje_id: UUID, cont: Contenedor = Depends(contenedor)) -> Personaje:
    return cont.servicio_personajes.obtener(personaje_id)


@router.get(
    "/{personaje_id}/binario",
    summary="Instantánea MessagePack del personaje",
    response_class=Response,
    responses={200: {"content": {"application/msgpack": {}}}},
)
def binario(personaje_id: UUID, cont: Contenedor = Depends(contenedor)) -> Response:
    personaje = cont.servicio_personajes.obtener(personaje_id)
    contenido = empaquetar(personaje)
    return Response(
        content=contenido,
        media_type="application/msgpack",
        headers={
            "Content-Disposition": f'inline; filename="{personaje.slug}.msgpack"',
            "Content-Length": str(len(contenido)),
        },
    )


@router.post(
    "",
    response_model=Personaje,
    status_code=status.HTTP_201_CREATED,
    summary="Alta de personaje",
)
def crear(
    alta: PersonajeAlta,
    respuesta: Response,
    cont: Contenedor = Depends(contenedor),
    _: Sesion = Depends(editor),
) -> Personaje:
    creado = cont.servicio_personajes.crear(alta)
    respuesta.headers["Location"] = f"/api/v1/personajes/{creado.id}"
    return creado


@router.patch("/{personaje_id}", response_model=Personaje, summary="Modificación parcial")
def modificar(
    personaje_id: UUID,
    parche: PersonajeParche,
    cont: Contenedor = Depends(contenedor),
    _: Sesion = Depends(editor),
) -> Personaje:
    return cont.servicio_personajes.actualizar(personaje_id, parche)


@router.delete(
    "/{personaje_id}",
    status_code=status.HTTP_204_NO_CONTENT,
    summary="Baja lógica y liberación de medios",
)
def eliminar(
    personaje_id: UUID,
    cont: Contenedor = Depends(contenedor),
    _: Sesion = Depends(solo_admin),
) -> Response:
    cont.servicio_personajes.eliminar(personaje_id)
    return Response(status_code=status.HTTP_204_NO_CONTENT)


@router.put(
    "/{personaje_id}/ubicacion-muggle",
    response_model=Personaje,
    summary="Coordenadas y nombre del lugar favorito",
)
def ubicacion(
    personaje_id: UUID,
    entrada: UbicacionEntrada,
    cont: Contenedor = Depends(contenedor),
    _: Sesion = Depends(editor),
) -> Personaje:
    return cont.servicio_personajes.guardar_ubicacion(personaje_id, entrada)


@router.post(
    "/{personaje_id}/autorretrato",
    response_model=Personaje,
    status_code=status.HTTP_201_CREATED,
    summary="Subida del autorretrato muggle",
)
def autorretrato(
    personaje_id: UUID,
    archivo: UploadFile = File(..., description="JPEG, PNG o WebP de hasta 5 MB"),
    cont: Contenedor = Depends(contenedor),
    _: Sesion = Depends(editor),
) -> Personaje:
    return cont.servicio_medios.guardar_autorretrato(
        personaje_id, archivo.file.read(), archivo.content_type
    )


@router.post(
    "/{personaje_id}/video",
    response_model=Personaje,
    status_code=status.HTTP_201_CREATED,
    summary="Vídeo de presentación de 60 s como máximo",
)
def video(
    personaje_id: UUID,
    archivo: UploadFile = File(..., description="MP4 de hasta 80 MB y 60 s"),
    cont: Contenedor = Depends(contenedor),
    _: Sesion = Depends(editor),
) -> Personaje:
    return cont.servicio_medios.guardar_video(
        personaje_id, archivo.file.read(), archivo.content_type
    )
