"""API de revisión de los datos dudosos.

Solo el administrador ve y decide: son datos que pueden corregir la ficha que
otros clientes ya están mostrando.
"""

from __future__ import annotations

from uuid import UUID

from fastapi import APIRouter, Depends, Query

from app.contenedor import Contenedor
from app.deps import Sesion, contenedor, solo_admin
from app.modelos.dominio import EstadoRevision, Pendiente, RevisionAplicada, RevisionDecision

router = APIRouter(prefix="/reviews", tags=["revisión"])


def listar(
    cont: Contenedor = Depends(contenedor),
    _: Sesion = Depends(solo_admin),
    personaje: str | None = Query(None, description="Slug del personaje"),
    estado: EstadoRevision | None = Query(None, description="PENDIENTE, ACEPTADO o DESCARTADO"),
) -> list[Pendiente]:
    """``GET /reviews`` (ADMIN): datos dudosos de la importación, por personaje y
    estado.
    """
    return cont.servicio_revision.listar(personaje, estado)


def resolver(
    revision_id: UUID,
    decision: RevisionDecision,
    cont: Contenedor = Depends(contenedor),
    sesion: Sesion = Depends(solo_admin),
) -> RevisionAplicada:
    """``PATCH /reviews/{id}`` (ADMIN): acepta o descarta el dato y lo aplica a la
    ficha.
    """
    return cont.servicio_revision.resolver(revision_id, decision, sesion.correo)


router.add_api_route("", listar, methods=["GET"], summary="Datos pendientes de revisión")
router.add_api_route(
    "/{revision_id}",
    resolver,
    methods=["PATCH"],
    summary="Aceptar o descartar un dato pendiente",
)
