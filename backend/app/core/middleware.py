"""Middleware de traza y registro de peticiones.

Cada petición recibe un ``X-Request-Id`` (se respeta el del cliente si lo trae),
ese identificador entra en todos los logs de la petición y se devuelve en la
respuesta y en el cuerpo de error. Es lo que permite reconstruir una operación
completa durante la demostración.
"""

from __future__ import annotations

import time
from uuid import uuid4

from starlette.middleware.base import BaseHTTPMiddleware, RequestResponseEndpoint
from starlette.requests import Request
from starlette.responses import Response

from app.core.logging import fijar_traza, limpiar_traza, obtener_logger

LOGGER = obtener_logger("anuario.peticiones")


class TrazadorMiddleware(BaseHTTPMiddleware):
    """Propaga la traza y deja una línea de log por petición."""

    async def dispatch(self, request: Request, call_next: RequestResponseEndpoint) -> Response:
        """Asigna la traza, ejecuta la petición, la registra con su duración y devuelve
        ``X-Request-Id``.
        """
        traza = request.headers.get("X-Request-Id") or uuid4().hex[:12]
        request.state.traza_id = traza
        fijar_traza(traza)
        inicio = time.perf_counter()

        try:
            respuesta = await call_next(request)
        except Exception:
            # El manejador global convertirá la excepción en ERROR_INTERNO; aquí
            # solo queda la traza, sin tocar la respuesta (que no existe).
            self._registrar(request, 500, inicio)
            raise
        finally:
            limpiar_traza()

        self._registrar(request, respuesta.status_code, inicio)
        respuesta.headers["X-Request-Id"] = traza
        return respuesta

    @staticmethod
    def _registrar(request: Request, estado: int, inicio: float) -> None:
        """Escribe una línea de log por petición con método, ruta, estado, milisegundos
        y rol.
        """
        LOGGER.info(
            "peticion",
            metodo=request.method,
            ruta=request.url.path,
            estado=estado,
            ms=int((time.perf_counter() - inicio) * 1000),
            rol=getattr(request.state, "rol", "anonimo"),
        )
