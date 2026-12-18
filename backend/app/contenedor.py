"""Contenedor de dependencias.

Un único punto donde se decide qué implementación se usa. Cambiar de memoria a
PostgreSQL o de memoria a BaseX es cambiar una variable de entorno, no el código
de los servicios ni de los routers.
"""

from __future__ import annotations

from dataclasses import dataclass

from app.core.config import Ajustes
from app.repos.base import (
    AlmacenXml,
    RepositorioImportaciones,
    RepositorioPersonajes,
    RepositorioRevisiones,
    RepositorioUsuarios,
)
from app.repos.basex import BaseXRest, XmlMemoria
from app.repos.medios import AlmacenMedios
from app.repos.memoria import (
    ImportacionesMemoria,
    PersonajesMemoria,
    RevisionesMemoria,
    UsuariosMemoria,
)
from app.repos.postgres import (
    ImportacionesPostgres,
    PersonajesPostgres,
    RevisionesPostgres,
    UsuariosPostgres,
)
from app.servicios.cache import ServicioCache
from app.servicios.csv_io import ServicioCsv
from app.servicios.importacion import ClientePotterDB, ServicioImportacion
from app.servicios.medios import ServicioMedios
from app.servicios.personajes import ServicioPersonajes
from app.servicios.revision import ServicioRevision
from app.servicios.xml_anuario import ServicioXml


@dataclass(slots=True)
class Contenedor:
    """Repositorios y servicios ya cableados."""

    ajustes: Ajustes
    personajes: RepositorioPersonajes
    usuarios: RepositorioUsuarios
    importaciones: RepositorioImportaciones
    revisiones: RepositorioRevisiones
    almacen_xml: AlmacenXml
    medios: AlmacenMedios
    cliente_potterdb: ClientePotterDB
    servicio_xml: ServicioXml
    servicio_personajes: ServicioPersonajes
    servicio_medios: ServicioMedios
    servicio_importacion: ServicioImportacion
    servicio_cache: ServicioCache
    servicio_csv: ServicioCsv
    servicio_revision: ServicioRevision


def construir_contenedor(ajustes: Ajustes) -> Contenedor:
    """Crea las implementaciones que pide la configuración."""
    if ajustes.usa_postgres:
        personajes: RepositorioPersonajes = PersonajesPostgres(ajustes)
        usuarios: RepositorioUsuarios = UsuariosPostgres(ajustes)
        importaciones: RepositorioImportaciones = ImportacionesPostgres(ajustes)
        revisiones: RepositorioRevisiones = RevisionesPostgres(ajustes)
    else:
        personajes = PersonajesMemoria()
        usuarios = UsuariosMemoria()
        importaciones = ImportacionesMemoria()
        revisiones = RevisionesMemoria()

    almacen_xml: AlmacenXml = BaseXRest(ajustes) if ajustes.usa_basex else XmlMemoria()
    medios = AlmacenMedios(ajustes)
    servicio_xml = ServicioXml(almacen_xml, ajustes.directorio_xsd)
    servicio_personajes = ServicioPersonajes(personajes, servicio_xml, medios)
    servicio_medios = ServicioMedios(personajes, medios, servicio_xml)
    cliente_potterdb = ClientePotterDB(ajustes)

    return Contenedor(
        ajustes=ajustes,
        personajes=personajes,
        usuarios=usuarios,
        importaciones=importaciones,
        revisiones=revisiones,
        almacen_xml=almacen_xml,
        medios=medios,
        cliente_potterdb=cliente_potterdb,
        servicio_xml=servicio_xml,
        servicio_personajes=servicio_personajes,
        servicio_medios=servicio_medios,
        servicio_importacion=ServicioImportacion(
            personajes,
            servicio_xml,
            cliente_potterdb,
            ajustes,
            servicio_medios,
            revisiones=revisiones,
        ),
        servicio_cache=ServicioCache(personajes, servicio_xml, ajustes),
        servicio_csv=ServicioCsv(personajes, servicio_personajes, servicio_xml),
        servicio_revision=ServicioRevision(revisiones, servicio_personajes),
    )
