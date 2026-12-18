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

    def insertar(self, personaje: Personaje) -> Personaje:
        """Da de alta la ficha; lanza ``CONFLICTO_SLUG`` (409) si el slug ya existe."""

    def obtener(self, personaje_id: UUID) -> Personaje | None:
        """Devuelve la ficha por id, o ``None`` si no existe o está dada de baja."""

    def obtener_por_slug(self, slug: str) -> Personaje | None:
        """Devuelve la ficha por su slug, o ``None`` si no existe o está dada de baja."""

    def listar(self, filtro: FiltroPersonajes) -> tuple[list[Personaje], int]:
        """Aplica búsqueda, filtros, orden y paginación; devuelve la página y el total
        sin paginar.
        """

    def actualizar(self, personaje_id: UUID, cambios: dict[str, object]) -> Personaje | None:
        """Aplica los cambios, marca los campos editados y devuelve la ficha, o ``None``
        si no existe.
        """

    def eliminar(self, personaje_id: UUID) -> Personaje | None:
        """Baja lógica: marca la ficha como eliminada y suelta sus medios; ``None`` si
        no existe.
        """

    def todas(self) -> list[Personaje]:
        """Todas las fichas activas, sin paginar (caché binaria, XML e informes)."""

    def upsert_importado(self, personaje: Personaje, forzar_origen: bool = False) -> str:
        """Alta o reimportación por slug respetando ``campos_editados``; devuelve
        ``creado``, ``actualizado`` o ``conservado``.
        """

    def asociar_medio(self, personaje_id: UUID, tipo: str, material: MaterialInfo) -> Personaje | None:
        """Enlaza un medio ya guardado (retrato, autorretrato o vídeo) con la ficha."""

    def guardar_ubicacion(self, personaje_id: UUID, ubicacion: UbicacionMuggle) -> Personaje | None:
        """Guarda la ubicación muggle como valor compuesto y la marca como editada."""

    def contar_por_casa(self) -> dict[str, int]:
        """Número de fichas activas por casa."""


class RepositorioUsuarios(Protocol):
    """Cuentas de la API para el login por JWT."""

    def obtener_por_correo(self, correo: str) -> Usuario | None:
        """Busca la cuenta por correo sin distinguir mayúsculas."""

    def crear(self, usuario: Usuario) -> Usuario:
        """Guarda una cuenta nueva con la contraseña ya cifrada."""

    def hay_usuarios(self) -> bool:
        """Indica si ya existe alguna cuenta (para sembrar solo la primera vez)."""


class RepositorioImportaciones(Protocol):
    """Trabajos de ingesta con checkpoint por página."""

    def crear(self, importacion: Importacion) -> Importacion:
        """Registra una importación nueva."""

    def obtener(self, importacion_id: UUID) -> Importacion | None:
        """Devuelve una importación por id, o ``None``."""

    def actualizar(self, importacion_id: UUID, cambios: dict[str, object]) -> Importacion | None:
        """Aplica cambios (estado, recuentos, fin) a una importación registrada."""

    def en_curso(self) -> Importacion | None:
        """Devuelve la importación que sigue en curso, si hay alguna."""


class RepositorioRevisiones(Protocol):
    """Datos dudosos de la importación pendientes de una persona."""

    def guardar(self, pendiente: Pendiente) -> Pendiente:
        """Guarda un dato dudoso para revisión humana."""

    def obtener(self, revision_id: UUID) -> Pendiente | None:
        """Devuelve una revisión por id, o ``None``."""

    def listar(
        self,
        personaje_id: UUID | None = None,
        estado: EstadoRevision | None = None,
    ) -> list[Pendiente]:
        """Revisiones filtradas por personaje y por estado (ambos opcionales)."""

    def pendientes_de(self, personaje_id: UUID) -> list[Pendiente]:
        """Revisiones todavía pendientes de un personaje."""

    def resolver(
        self,
        revision_id: UUID,
        estado: EstadoRevision,
        valor: str | None,
        usuario: str,
    ) -> Pendiente | None:
        """Acepta o descarta una revisión, con el valor final y quién la resolvió."""


class AlmacenXml(Protocol):
    """Base XML nativa: ficha editorial, identidad de solo lectura y consultas.

    La identidad (slug, nombre, casa y rol) se fusiona desde PostgreSQL; el
    bloque editorial solo cambia por el PUT de la API. Nunca se reconstruye el
    documento entero, que es lo que perdería el trabajo del anuario.
    """

    nombre: str

    def crear_si_falta(self, slug: str, documento: str) -> bool:
        """Guarda el documento si el slug aún no tiene uno; devuelve si lo ha creado."""

    def fusionar_identidad(self, slug: str, nombre: str, casa: str, rol: str) -> None:
        """Actualiza solo slug, nombre, casa y rol del documento; la parte editorial no
        se toca.
        """

    def guardar_editorial(self, slug: str, fragmento: str) -> None:
        """Sustituye el bloque ``<editorial>`` del documento por el fragmento dado."""

    def obtener(self, slug: str) -> str | None:
        """Devuelve el documento XML de un personaje, o ``None``."""

    def listar(self, casa: str | None, consulta: str | None) -> str:
        """Devuelve las fichas como un documento ``<fichas>``, filtradas por casa o
        texto.
        """

    def consulta(self, xquery: str) -> str:
        """Ejecuta una XQuery de solo lectura y devuelve el resultado como texto."""

    def disponible(self) -> bool:
        """Indica si la base XML responde."""
