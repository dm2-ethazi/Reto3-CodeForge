"""Arranque de la API del anuario.

Orden de montaje: logs, contenedor, ciclo de vida (usuarios semilla, directorios),
middlewares y routers bajo ``/api/v1``. ``/health`` queda fuera del prefijo para
que el healthcheck de Compose no dependa de la versión de la API.
"""

from __future__ import annotations

import time
from collections.abc import AsyncIterator
from contextlib import asynccontextmanager

from fastapi import APIRouter, FastAPI
from fastapi.middleware.cors import CORSMiddleware

from app.contenedor import Contenedor, construir_contenedor
from app.core.config import Ajustes
from app.core.errors import registrar_manejadores
from app.core.logging import configurar_logs, obtener_logger
from app.core.middleware import TrazadorMiddleware
from app.core.migraciones import aplicar as aplicar_migraciones
from app.core.security import hash_clave
from app.datos_demo import personajes_demo
from app.modelos.dominio import Rol, Usuario
from app.routers import (
    auth,
    cache,
    casas,
    export,
    importacion,
    informes,
    logs,
    media,
    personajes,
    revision,
    salud,
    xml,
)

LOGGER = obtener_logger("anuario")

DESCRIPCION = """
API del **Anuario Digital de Hogwarts** (Reto 3).

El backend es el núcleo: normaliza datos de PotterDB, los conserva en JSON, CSV,
XML en BaseX, binario MessagePack y PostgreSQL objeto-relacional, y los expone a
los tres clientes (escritorio JavaFX, escena Unity y app Android).

Los errores siempre llegan como `{codigo, mensaje, traza_id}` y cada respuesta
incluye `X-Request-Id` para seguir la traza en los logs.
"""


def _preparar_directorios(cont: Contenedor) -> None:
    """Crea las carpetas de medios, instantáneas y exportaciones si no existen."""
    for ruta in (
        cont.ajustes.medios_dir,
        cont.ajustes.instantaneas_dir,
        cont.ajustes.exportaciones_dir,
    ):
        ruta.mkdir(parents=True, exist_ok=True)


def _sembrar_usuarios(cont: Contenedor) -> None:
    """Crea las cuentas de demostración solo si la tabla está vacía."""
    if cont.usuarios.hay_usuarios():
        return
    semillas = (
        (cont.ajustes.admin_correo, cont.ajustes.admin_clave, Rol.ADMIN),
        (cont.ajustes.auror_correo, cont.ajustes.auror_clave, Rol.AUROR),
    )
    for correo, clave, rol in semillas:
        if not correo or not clave:
            continue
        cont.usuarios.crear(Usuario(correo=correo, rol=rol, hash_clave=hash_clave(clave)))
        # Nunca se registra la contraseña, solo la identidad creada.
        LOGGER.info("usuario_sembrado", correo=correo, rol=rol.value)


def _sembrar_personajes(cont: Contenedor) -> None:
    """Sin PostgreSQL, el repositorio en memoria arranca con los datos de demo."""
    if cont.ajustes.usa_postgres or not cont.ajustes.sembrar_demo:
        return
    if cont.personajes.todas():
        return
    sembrar = getattr(cont.personajes, "sembrar", None)
    if sembrar is None:
        return
    demo = personajes_demo()
    sembrar(demo)
    LOGGER.info("personajes_demo_sembrados", total=len(demo))


def _esperar_basex(cont: Contenedor) -> bool:
    """En Compose, BaseX puede tardar más que la API en aceptar peticiones."""
    if cont.almacen_xml.nombre != "basex":
        return True
    limite = time.monotonic() + cont.ajustes.basex_espera_s
    while time.monotonic() < limite:
        if cont.almacen_xml.disponible():
            return True
        time.sleep(2)
    return False


def _sincronizar_xml(cont: Contenedor) -> None:
    """Enlaza el catálogo con BaseX: crea lo que falte y fusiona identidad.

    Sin esto, un volumen de BaseX recién creado solo tendría los documentos que
    se escriban a partir de ese arranque, y el listado XML no coincidiría con
    el catálogo. Nunca se reconstruye la parte editorial.
    """
    if cont.almacen_xml.nombre != "basex":
        return
    if not _esperar_basex(cont):
        LOGGER.warning("xml_no_disponible_al_arranque")
        return
    try:
        personajes = cont.personajes.todas()
    except Exception:  # noqa: BLE001 - el arranque no depende del volcado XML
        LOGGER.warning("xml_sin_sincronizar_al_arranque")
        return
    for personaje in personajes:
        cont.servicio_xml.sincronizar(personaje)
    LOGGER.info("xml_sincronizado", total=len(personajes), modo="fusión de identidad")


def crear_aplicacion(config: Ajustes | None = None) -> FastAPI:
    """Fábrica de la aplicación; las pruebas le pasan sus propios ajustes."""
    ajustes = config or Ajustes()
    configurar_logs(ajustes.logs_nivel, ajustes.logs_fichero)
    cont = construir_contenedor(ajustes)

    @asynccontextmanager
    async def ciclo(_: FastAPI) -> AsyncIterator[None]:
        """Ciclo de vida: prepara carpetas, migra, siembra usuarios y demo, enlaza BaseX
        y registra el arranque y la parada.
        """
        _preparar_directorios(cont)
        aplicar_migraciones(ajustes)
        _sembrar_usuarios(cont)
        _sembrar_personajes(cont)
        _sincronizar_xml(cont)
        if ajustes.entorno != "dev" and "cambiar-en-produccion" in ajustes.jwt_secreto:
            LOGGER.warning("jwt_secreto_por_defecto", entorno=ajustes.entorno)
        LOGGER.info(
            "arranque",
            version=ajustes.version,
            entorno=ajustes.entorno,
            persistencia="postgresql" if ajustes.usa_postgres else "memoria",
            xml=cont.almacen_xml.nombre,
        )
        yield
        LOGGER.info("parada")

    app = FastAPI(
        title="Anuario Digital de Hogwarts",
        description=DESCRIPCION,
        version=ajustes.version,
        lifespan=ciclo,
        openapi_url="/openapi.json",
        docs_url="/docs",
        redoc_url="/redoc",
    )
    app.state.ajustes = ajustes
    app.state.contenedor = cont

    app.add_middleware(TrazadorMiddleware)
    app.add_middleware(
        CORSMiddleware,
        allow_origins=ajustes.cors_origenes,
        allow_methods=["*"],
        allow_headers=["*"],
        expose_headers=[
            "X-Request-Id",
            "ETag",
            "Content-Range",
            "Accept-Ranges",
            "Location",
            "Content-Disposition",
        ],
    )
    registrar_manejadores(app)

    app.include_router(salud.router)
    api = APIRouter(prefix="/api/v1")
    for modulo in (
        auth,
        casas,
        personajes,
        media,
        export,
        importacion,
        xml,
        informes,
        cache,
        revision,
        logs,
    ):
        api.include_router(modulo.router)
    # Alias en castellano: siguen funcionando pero no ensucian el OpenAPI.
    for modulo in (personajes, importacion, xml):
        api.include_router(modulo.router_alias)
    app.include_router(api)
    return app


app = crear_aplicacion()
