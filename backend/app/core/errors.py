"""Errores normalizados de la API.

Cualquier fallo sale con el cuerpo que fija el contrato (apartado 5.3 y anexo
B.3)::

    {"codigo": "NO_ENCONTRADO", "mensaje": "...", "traza_id": "..."}

Nunca se devuelve una traza técnica ni el detalle de una excepción.
"""

from __future__ import annotations

from typing import Any

from fastapi import FastAPI, Request
from fastapi.exceptions import RequestValidationError
from fastapi.responses import JSONResponse
from starlette.exceptions import HTTPException as StarletteHTTPException

from app.core.logging import obtener_logger

LOGGER = obtener_logger("anuario.errores")


class ApiError(Exception):
    """Error de negocio con código estable, estado HTTP y mensaje en castellano."""

    def __init__(
        self,
        codigo: str,
        mensaje: str,
        estado: int = 400,
        detalles: list[dict[str, Any]] | None = None,
    ) -> None:
        """Guarda el código estable, el mensaje para el usuario, el estado HTTP y los
        detalles por campo.
        """
        super().__init__(mensaje)
        self.codigo = codigo
        self.mensaje = mensaje
        self.estado = estado
        self.detalles = detalles


# --- Atajos de los códigos que aparecen en el contrato ---------------------


def no_encontrado(mensaje: str = "El recurso no existe.") -> ApiError:
    """Error 404 ``NO_ENCONTRADO`` para un recurso que no existe."""
    return ApiError("NO_ENCONTRADO", mensaje, 404)


def no_autenticado(mensaje: str = "Token ausente, caducado o inválido.") -> ApiError:
    """Error 401 ``NO_AUTENTICADO``: falta el token, ha caducado o no es válido."""
    return ApiError("NO_AUTENTICADO", mensaje, 401)


def sin_permiso(mensaje: str = "El rol del token no permite esta operación.") -> ApiError:
    """Error 403 ``SIN_PERMISO``: el rol del token no puede hacer esta operación."""
    return ApiError("SIN_PERMISO", mensaje, 403)


def validacion(mensaje: str, detalles: list[dict[str, Any]] | None = None) -> ApiError:
    """Error 422 ``VALIDACION`` con la lista de campos rechazados en ``detalles``."""
    return ApiError("VALIDACION", mensaje, 422, detalles)


# --- Formato de la respuesta ----------------------------------------------


def cuerpo_error(codigo: str, mensaje: str, traza_id: str, detalles: list[dict[str, Any]] | None) -> dict[str, Any]:
    """Construye el cuerpo JSON común a todos los errores; ``detalles`` solo aparece si
    hay.
    """
    cuerpo: dict[str, Any] = {"codigo": codigo, "mensaje": mensaje, "traza_id": traza_id}
    if detalles:
        cuerpo["detalles"] = detalles
    return cuerpo


def _traza(request: Request) -> str:
    """Identificador de traza de la petición, o ``-`` si el middleware no llegó a
    fijarlo.
    """
    return str(getattr(request.state, "traza_id", "-"))


def _respuesta(request: Request, error: ApiError) -> JSONResponse:
    # Los 4xx se registran como aviso; los 5xx ya se registran como error.
    """Registra el error (aviso si es 4xx, error si es 5xx) y lo convierte en la
    respuesta JSON del contrato.
    """
    nivel = "warning" if error.estado < 500 else "error"
    getattr(LOGGER, nivel)(
        "error_api",
        codigo=error.codigo,
        estado=error.estado,
        ruta=request.url.path,
        metodo=request.method,
    )
    return JSONResponse(
        status_code=error.estado,
        content=cuerpo_error(error.codigo, error.mensaje, _traza(request), error.detalles),
        # La traza también viaja en la cabecera de las respuestas de error: en un
        # 500 el middleware ya no puede añadirla porque la excepción lo atraviesa.
        headers={"X-Request-Id": _traza(request)},
    )


async def _manejar_api_error(request: Request, exc: Exception) -> JSONResponse:
    """Manejador de los errores de negocio lanzados como ``ApiError``."""
    assert isinstance(exc, ApiError)
    return _respuesta(request, exc)


async def _manejar_validacion(request: Request, exc: Exception) -> JSONResponse:
    """Traduce los errores de esquema de Pydantic a ``VALIDACION`` con un detalle por
    campo.
    """
    assert isinstance(exc, RequestValidationError)
    detalles = [
        {
            "campo": ".".join(str(parte) for parte in error.get("loc", ()) if parte != "body"),
            "motivo": str(error.get("msg", "")),
        }
        for error in exc.errors()
    ]
    return _respuesta(request, validacion("La petición no cumple el esquema.", detalles))


async def _manejar_http(request: Request, exc: Exception) -> JSONResponse:
    """Traduce las excepciones HTTP de Starlette (404 de ruta, 405...) a los códigos del
    contrato.
    """
    assert isinstance(exc, StarletteHTTPException)
    codigos = {401: "NO_AUTENTICADO", 403: "SIN_PERMISO", 404: "NO_ENCONTRADO", 405: "METODO_NO_PERMITIDO"}
    codigo = codigos.get(exc.status_code, "ERROR_HTTP")
    mensaje = exc.detail if isinstance(exc.detail, str) else "La petición no se pudo procesar."
    return _respuesta(request, ApiError(codigo, mensaje, exc.status_code))


async def _manejar_inesperado(request: Request, exc: Exception) -> JSONResponse:
    """Último recurso: registra la excepción y responde 500 ``ERROR_INTERNO`` sin
    filtrar la traza técnica.
    """
    LOGGER.error(
        "error_interno",
        ruta=request.url.path,
        metodo=request.method,
        excepcion=type(exc).__name__,
        detalle=str(exc),
    )
    return _respuesta(
        request,
        ApiError("ERROR_INTERNO", "Fallo inesperado. Queda registrado con su traza.", 500),
    )


def registrar_manejadores(app: FastAPI) -> None:
    """Engancha los cuatro manejadores al arrancar la aplicación."""
    app.add_exception_handler(ApiError, _manejar_api_error)
    app.add_exception_handler(RequestValidationError, _manejar_validacion)
    app.add_exception_handler(StarletteHTTPException, _manejar_http)
    app.add_exception_handler(Exception, _manejar_inesperado)


__all__ = [
    "ApiError",
    "cuerpo_error",
    "no_autenticado",
    "no_encontrado",
    "registrar_manejadores",
    "sin_permiso",
    "validacion",
]
