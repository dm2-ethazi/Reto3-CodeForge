"""Contratos de persistencia.

Los servicios dependen de estos protocolos, nunca de un SGBD concreto. Eso
permite que el CI (sin PostgreSQL ni BaseX) use las implementaciones en memoria
y que el despliegue real use PostgreSQL y BaseX sin tocar routers ni servicios.
"""

from __future__ import annotations

from dataclasses import dataclass
from typing import Protocol
from uuid import UUID

from app.modelos.dominio import (
    EstadoRevision,
    FiltroPersonajes,
    Importacion,
    Pendiente,
    Personaje,
    UbicacionMuggle,
    Usuario,
)

# Tipos de material admitidos, en línea con la tabla ``material`` del DDL.
TIPOS_MEDIO = ("RETRATO", "AUTORRETRATO", "VIDEO")


@dataclass(frozen=True, slots=True)
class MaterialInfo:
    """Metadatos de un binario almacenado por huella."""

    sha256: str
    tipo: str
    mime: str
    bytes: int
    ruta: str
    duracion_s: int | None = None
    miniatura: str | None = None
    poster: str | None = None


class RepositorioPersonajes(Protocol):
    """Operaciones del catálogo, con baja lógica y UPSERT por slug."""

    def insertar(self, personaje: Personaje) -> Personaje: ...

    def obtener(self, personaje_id: UUID) -> Personaje | None: ...

    def obtener_por_slug(self, slug: str) -> Personaje | None: ...

    def listar(self, filtro: FiltroPersonajes) -> tuple[list[Personaje], int]: ...

    def actualizar(self, personaje_id: UUID, cambios: dict[str, object]) -> Personaje | None: ...

    def eliminar(self, personaje_id: UUID) -> Personaje | None: ...

    def todas(self) -> list[Personaje]: ...

    def upsert_importado(self, personaje: Personaje, forzar_origen: bool = False) -> str: ...

    def asociar_medio(self, personaje_id: UUID, tipo: str, material: MaterialInfo) -> Personaje | None: ...

    def guardar_ubicacion(self, personaje_id: UUID, ubicacion: UbicacionMuggle) -> Personaje | None: ...

    def contar_por_casa(self) -> dict[str, int]: ...


class RepositorioUsuarios(Protocol):
    """Cuentas de la API para el login por JWT."""

    def obtener_por_correo(self, correo: str) -> Usuario | None: ...

    def crear(self, usuario: Usuario) -> Usuario: ...

    def hay_usuarios(self) -> bool: ...


class RepositorioImportaciones(Protocol):
    """Trabajos de ingesta con checkpoint por página."""

    def crear(self, importacion: Importacion) -> Importacion: ...

    def obtener(self, importacion_id: UUID) -> Importacion | None: ...

    def actualizar(self, importacion_id: UUID, cambios: dict[str, object]) -> Importacion | None: ...

    def en_curso(self) -> Importacion | None: ...


class RepositorioRevisiones(Protocol):
    """Datos dudosos de la importación pendientes de una persona."""

    def guardar(self, pendiente: Pendiente) -> Pendiente: ...

    def obtener(self, revision_id: UUID) -> Pendiente | None: ...

    def listar(
        self,
        personaje_id: UUID | None = None,
        estado: EstadoRevision | None = None,
    ) -> list[Pendiente]: ...

    def pendientes_de(self, personaje_id: UUID) -> list[Pendiente]: ...

    def resolver(
        self,
        revision_id: UUID,
        estado: EstadoRevision,
        valor: str | None,
        usuario: str,
    ) -> Pendiente | None: ...


class AlmacenXml(Protocol):
    """Base XML nativa: ficha editorial, identidad de solo lectura y consultas.

    La identidad (slug, nombre, casa y rol) se fusiona desde PostgreSQL; el
    bloque editorial solo cambia por el PUT de la API. Nunca se reconstruye el
    documento entero, que es lo que perdería el trabajo del anuario.
    """

    nombre: str

    def crear_si_falta(self, slug: str, documento: str) -> bool: ...

    def fusionar_identidad(self, slug: str, nombre: str, casa: str, rol: str) -> None: ...

    def guardar_editorial(self, slug: str, fragmento: str) -> None: ...

    def obtener(self, slug: str) -> str | None: ...

    def listar(self, casa: str | None, consulta: str | None) -> str: ...

    def consulta(self, xquery: str) -> str: ...

    def disponible(self) -> bool: ...
