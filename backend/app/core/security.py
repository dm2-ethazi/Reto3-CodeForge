"""Contraseñas y tokens.

- Contraseñas con **Argon2id** y sal aleatoria (contrato 5.4); nunca se registran.
- Tokens **JWT HS256** de 30 minutos, con el rol dentro del propio token para que
  la API siga siendo sin estado y los tres clientes compartan el mismo contrato.
"""

from __future__ import annotations

from datetime import UTC, datetime, timedelta
from typing import Any
from uuid import UUID

from argon2 import PasswordHasher
from argon2.exceptions import InvalidHashError, VerifyMismatchError
from jose import JWTError, jwt

from app.core.config import Ajustes
from app.core.errors import ApiError, no_autenticado
from app.modelos.dominio import Rol, Usuario

ALGORITMO = "HS256"
_hash = PasswordHasher()


def hash_clave(clave: str) -> str:
    """Devuelve el hash Argon2id de una contraseña en claro."""
    return _hash.hash(clave)


def verificar_clave(hash_guardado: str, clave: str) -> bool:
    """Comprueba una contraseña contra su hash sin filtrar el motivo del fallo."""
    try:
        return _hash.verify(hash_guardado, clave)
    except (VerifyMismatchError, InvalidHashError):
        return False


def crear_token(usuario: Usuario, ajustes: Ajustes) -> tuple[str, datetime]:
    """Emite el token y devuelve también su instante de caducidad."""
    expira = datetime.now(UTC) + timedelta(minutes=ajustes.jwt_minutos)
    carga: dict[str, Any] = {
        "sub": str(usuario.id),
        "correo": usuario.correo,
        "rol": usuario.rol.value,
        "exp": int(expira.timestamp()),
        "iat": int(datetime.now(UTC).timestamp()),
    }
    return jwt.encode(carga, ajustes.jwt_secreto, algorithm=ALGORITMO), expira


def leer_token(token: str, ajustes: Ajustes) -> tuple[UUID, str, Rol]:
    """Valida el token y extrae identificador, correo y rol."""
    try:
        carga = jwt.decode(token, ajustes.jwt_secreto, algorithms=[ALGORITMO])
        return UUID(str(carga["sub"])), str(carga["correo"]), Rol(str(carga["rol"]))
    except (JWTError, KeyError, ValueError) as exc:
        raise no_autenticado() from exc


def exigir_rol(rol: Rol, permitidos: tuple[Rol, ...]) -> None:
    """Lanza 403 si el rol no está entre los permitidos."""
    if rol not in permitidos:
        raise ApiError(
            "SIN_PERMISO",
            f"El rol {rol.value} no permite esta operación.",
            403,
        )
