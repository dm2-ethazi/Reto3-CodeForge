"""Dependencias compartidas por los routers.

Aquí se resuelven dos cosas: el acceso al contenedor (que vive en ``app.state``
para que las pruebas puedan inyectar otro) y la sesión del token, con su rol.
"""

from __future__ import annotations

from dataclasses import dataclass
from uuid import UUID

from fastapi import Depends, Request
from fastapi.security import HTTPAuthorizationCredentials, HTTPBearer

from app.contenedor import Contenedor
from app.core.config import Ajustes
from app.core.errors import no_autenticado
from app.core.security import exigir_rol, leer_token
from app.modelos.dominio import Rol

_bearer = HTTPBearer(
    auto_error=False,
    description="JWT emitido por POST /api/v1/auth/token",
)


@dataclass(frozen=True, slots=True)
class Sesion:
    """Identidad ya verificada que acompaña a la petición."""

    id: UUID
    correo: str
    rol: Rol


def contenedor(request: Request) -> Contenedor:
    """Contenedor de dependencias construido al arrancar la aplicación."""
    contenedor_app: Contenedor = request.app.state.contenedor
    return contenedor_app


def ajustes(request: Request) -> Ajustes:
    """Dependencia de FastAPI que devuelve los ajustes con los que se creó la
    aplicación.
    """
    config: Ajustes = request.app.state.ajustes
    return config


def sesion_actual(
    request: Request,
    credenciales: HTTPAuthorizationCredentials | None = Depends(_bearer),
    config: Ajustes = Depends(ajustes),
) -> Sesion:
    """Valida el JWT y devuelve la identidad; 401 si falta o no es válido."""
    if credenciales is None or not credenciales.credentials:
        raise no_autenticado()
    identificador, correo, rol = leer_token(credenciales.credentials, config)
    request.state.rol = rol.value
    return Sesion(id=identificador, correo=correo, rol=rol)


def requiere_roles(*permitidos: Rol):
    """Fábrica de dependencias que exige uno de los roles indicados."""

    def _dependencia(sesion: Sesion = Depends(sesion_actual)) -> Sesion:
        """Comprueba que el rol de la sesión está entre los permitidos y devuelve la
        sesión.
        """
        exigir_rol(sesion.rol, permitidos)
        return sesion

    return _dependencia


editor = requiere_roles(Rol.AUROR, Rol.ADMIN)
solo_admin = requiere_roles(Rol.ADMIN)
