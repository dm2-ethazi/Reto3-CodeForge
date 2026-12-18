"""Autenticación por JWT.

El login devuelve el token con nombres estándar OAuth2 (``access_token``,
``token_type``, ``expires_in``) porque los tres clientes usan librerías HTTP que
esperan ese formato. El rol viaja dentro del token: la API sigue sin estado.
"""

from __future__ import annotations

from fastapi import APIRouter, Depends

from app.contenedor import Contenedor
from app.core.errors import no_autenticado
from app.core.logging import obtener_logger
from app.core.security import crear_token, verificar_clave
from app.deps import Sesion, contenedor, sesion_actual
from app.modelos.dominio import Perfil, TokenEntrada, TokenRespuesta

router = APIRouter(prefix="/auth", tags=["autenticación"])
LOGGER = obtener_logger("anuario.auth")


@router.post("/token", response_model=TokenRespuesta, summary="Login y emisión de JWT")
def login(datos: TokenEntrada, cont: Contenedor = Depends(contenedor)) -> TokenRespuesta:
    """``POST /auth/token``: comprueba correo y clave y emite un JWT con el rol; mismo
    error si falla cualquiera de los dos.
    """
    usuario = cont.usuarios.obtener_por_correo(datos.correo)
    # Mismo error para usuario inexistente y clave incorrecta: no se filtra cuál falló.
    if usuario is None or not verificar_clave(usuario.hash_clave, datos.clave):
        LOGGER.warning("login_fallido", correo=datos.correo)
        raise no_autenticado("Credenciales incorrectas.")
    token, _ = crear_token(usuario, cont.ajustes)
    LOGGER.info("login_correcto", correo=usuario.correo, rol=usuario.rol.value)
    return TokenRespuesta(
        access_token=token,
        expires_in=cont.ajustes.jwt_minutos * 60,
        rol=usuario.rol,
        correo=usuario.correo,
    )


@router.get("/yo", response_model=Perfil, summary="Perfil del token actual")
def yo(sesion: Sesion = Depends(sesion_actual)) -> Perfil:
    """``GET /auth/yo``: identidad y rol del token enviado."""
    return Perfil(id=sesion.id, correo=sesion.correo, rol=sesion.rol)
