"""Implementaciones en memoria de los repositorios.

Su motivo no es pereza: el job ``backend`` del CI ejecuta ``pytest`` sin
PostgreSQL ni BaseX y la cobertura tiene que ser reproducible sin servicios.
La interfaz es exactamente la del repositorio SQL, de modo que cambiarlo sea
sustituir una línea del contenedor.
"""

from __future__ import annotations

from copy import deepcopy
from datetime import UTC, datetime
from threading import RLock
from uuid import UUID

from app.core.errors import ApiError
from app.core.texto import coincide, normalizar_texto
from app.modelos.dominio import (
    EstadoImportacion,
    EstadoRevision,
    FiltroPersonajes,
    Importacion,
    Pendiente,
    Personaje,
    UbicacionMuggle,
    Usuario,
)
from app.repos.base import MaterialInfo

CAMPOS_EDITABLES = (
    "nombre",
    "casa",
    "rol",
    "anio_nacimiento",
    "fecha_nacimiento",
    "lugar_nacimiento",
    "pais_nacimiento",
    "alias",
    "varita",
    "ubicacion_muggle",
)

_COLUMNA_MEDIO = {
    "RETRATO": "retrato",
    "AUTORRETRATO": "autorretrato",
    "VIDEO": "video",
}


def _ordenar(personajes: list[Personaje], orden: str) -> list[Personaje]:
    """Aplica el orden pedido; el prefijo ``-`` significa descendente."""
    descendente = orden.startswith("-")
    campo = orden.lstrip("-")
    claves = {
        "nombre": lambda p: normalizar_texto(p.nombre),
        "casa": lambda p: (p.casa.value, normalizar_texto(p.nombre)),
        "actualizado": lambda p: p.actualizado_en,
        "reciente": lambda p: p.actualizado_en,
    }
    clave = claves.get(campo, claves["nombre"])
    return sorted(personajes, key=clave, reverse=descendente)


class PersonajesMemoria:
    """Catálogo en memoria con la misma semántica que el repositorio SQL."""

    def __init__(self) -> None:
        self._datos: dict[UUID, Personaje] = {}
        self._lock = RLock()

    # --- Lectura -----------------------------------------------------------
    def obtener(self, personaje_id: UUID) -> Personaje | None:
        with self._lock:
            personaje = self._datos.get(personaje_id)
            if personaje is None or personaje.eliminado:
                return None
            return deepcopy(personaje)

    def obtener_por_slug(self, slug: str) -> Personaje | None:
        with self._lock:
            for personaje in self._datos.values():
                if personaje.slug == slug and not personaje.eliminado:
                    return deepcopy(personaje)
        return None

    def todas(self) -> list[Personaje]:
        with self._lock:
            return [deepcopy(p) for p in self._datos.values() if not p.eliminado]

    def listar(self, filtro: FiltroPersonajes) -> tuple[list[Personaje], int]:
        candidatos = self.todas()
        if filtro.casa is not None:
            candidatos = [p for p in candidatos if p.casa is filtro.casa]
        if filtro.rol:
            aguja = normalizar_texto(filtro.rol)
            candidatos = [p for p in candidatos if p.rol and aguja in normalizar_texto(p.rol)]
        if filtro.q:
            candidatos = [
                p
                for p in candidatos
                if coincide(filtro.q, p.nombre, p.lugar_nacimiento, p.pais_nacimiento, *p.alias)
            ]
        total = len(candidatos)
        ordenados = _ordenar(candidatos, filtro.orden)
        inicio = (filtro.pagina - 1) * filtro.tamano
        return ordenados[inicio : inicio + filtro.tamano], total

    def contar_por_casa(self) -> dict[str, int]:
        recuento: dict[str, int] = {}
        for personaje in self.todas():
            recuento[personaje.casa.value] = recuento.get(personaje.casa.value, 0) + 1
        return recuento

    # --- Escritura ---------------------------------------------------------
    def insertar(self, personaje: Personaje) -> Personaje:
        with self._lock:
            if any(p.slug == personaje.slug and not p.eliminado for p in self._datos.values()):
                raise ApiError(
                    "CONFLICTO_SLUG",
                    f"Ya existe un personaje con el slug «{personaje.slug}».",
                    409,
                )
            self._datos[personaje.id] = deepcopy(personaje)
            return deepcopy(personaje)

    def actualizar(self, personaje_id: UUID, cambios: dict[str, object]) -> Personaje | None:
        with self._lock:
            actual = self._datos.get(personaje_id)
            if actual is None or actual.eliminado:
                return None
            # ``model_copy`` conserva los campos internos (datos de origen) que
            # no se serializan y por tanto se perderían con ``model_dump``.
            marcados = sorted(set(cambios) & set(CAMPOS_EDITABLES))
            actualizado = actual.model_copy(
                update={
                    **cambios,
                    "actualizado_en": datetime.now(UTC),
                    "campos_editados": sorted(set(actual.campos_editados) | set(marcados)),
                }
            )
            self._datos[personaje_id] = actualizado
            return deepcopy(actualizado)

    def eliminar(self, personaje_id: UUID) -> Personaje | None:
        with self._lock:
            actual = self._datos.get(personaje_id)
            if actual is None or actual.eliminado:
                return None
            actual.eliminado = True
            actual.medios.retrato = None
            actual.medios.video = None
            actual.medios.autorretrato = None
            actual.actualizado_en = datetime.now(UTC)
            return deepcopy(actual)

    def asociar_medio(
        self, personaje_id: UUID, tipo: str, material: MaterialInfo
    ) -> Personaje | None:
        with self._lock:
            actual = self._datos.get(personaje_id)
            if actual is None or actual.eliminado:
                return None
            referencia = f"/media/{material.sha256}"
            setattr(actual.medios, _COLUMNA_MEDIO[tipo], referencia)
            actual.actualizado_en = datetime.now(UTC)
            return deepcopy(actual)

    def guardar_ubicacion(
        self, personaje_id: UUID, ubicacion: UbicacionMuggle
    ) -> Personaje | None:
        with self._lock:
            actual = self._datos.get(personaje_id)
            if actual is None or actual.eliminado:
                return None
            actual.ubicacion_muggle = ubicacion
            actual.campos_editados = sorted(set(actual.campos_editados) | {"ubicacion_muggle"})
            actual.actualizado_en = datetime.now(UTC)
            return deepcopy(actual)

    def upsert_importado(self, personaje: Personaje, forzar_origen: bool = False) -> str:
        """Inserta o actualiza respetando lo editado desde las apps (4.2)."""
        with self._lock:
            for existente in self._datos.values():
                if existente.slug != personaje.slug or existente.eliminado:
                    continue
                conservado = False
                for campo in (
                    "nombre",
                    "casa",
                    "rol",
                    "anio_nacimiento",
                    "fecha_nacimiento",
                    "lugar_nacimiento",
                    "pais_nacimiento",
                    "alias",
                    "varita",
                    "especie",
                    "genero",
                    "linaje",
                    "patronus",
                    "animagus",
                ):
                    if campo in existente.campos_editados and not forzar_origen:
                        conservado = True
                        continue
                    setattr(existente, campo, getattr(personaje, campo))
                existente.datos_origen = dict(personaje.datos_origen)
                existente.origen_actualizado_en = datetime.now(UTC)
                existente.campos_editados = [] if forzar_origen else existente.campos_editados
                existente.actualizado_en = datetime.now(UTC)
                # Los medios y la ubicación son del anuario; el retrato importado
                # se asocia aparte y solo si estaba vacío.
                return "conservado" if conservado else "actualizado"
            self._datos[personaje.id] = deepcopy(personaje)
            return "creado"

    def sembrar(self, personajes: list[Personaje]) -> None:
        """Carga datos de ejemplo sin pasar por la comprobación de slug."""
        with self._lock:
            for personaje in personajes:
                self._datos[personaje.id] = deepcopy(personaje)


class UsuariosMemoria:
    """Cuentas en memoria para el login."""

    def __init__(self) -> None:
        self._usuarios: dict[str, Usuario] = {}
        self._lock = RLock()

    def obtener_por_correo(self, correo: str) -> Usuario | None:
        with self._lock:
            return self._usuarios.get(correo.casefold())

    def crear(self, usuario: Usuario) -> Usuario:
        with self._lock:
            self._usuarios[usuario.correo.casefold()] = usuario
            return usuario

    def hay_usuarios(self) -> bool:
        with self._lock:
            return bool(self._usuarios)


class RevisionesMemoria:
    """Pendientes de revisión con la misma semántica que el repositorio SQL."""

    def __init__(self) -> None:
        self._datos: dict[UUID, Pendiente] = {}
        self._lock = RLock()

    def guardar(self, pendiente: Pendiente) -> Pendiente:
        """Idempotente por (personaje, campo, valor de origen): no duplica."""
        with self._lock:
            for existente in self._datos.values():
                if (
                    existente.personaje_id == pendiente.personaje_id
                    and existente.campo == pendiente.campo
                    and existente.valor_origen == pendiente.valor_origen
                ):
                    return deepcopy(existente)
            self._datos[pendiente.id] = deepcopy(pendiente)
            return deepcopy(pendiente)

    def obtener(self, revision_id: UUID) -> Pendiente | None:
        with self._lock:
            revision = self._datos.get(revision_id)
            return deepcopy(revision) if revision else None

    def listar(
        self,
        personaje_id: UUID | None = None,
        estado: EstadoRevision | None = None,
    ) -> list[Pendiente]:
        with self._lock:
            seleccion = [
                revision
                for revision in self._datos.values()
                if (personaje_id is None or revision.personaje_id == personaje_id)
                and (estado is None or revision.estado is estado)
            ]
        return [deepcopy(revision) for revision in sorted(seleccion, key=lambda r: r.creado_en)]

    def pendientes_de(self, personaje_id: UUID) -> list[Pendiente]:
        return self.listar(personaje_id, EstadoRevision.PENDIENTE)

    def resolver(
        self,
        revision_id: UUID,
        estado: EstadoRevision,
        valor: str | None,
        usuario: str,
    ) -> Pendiente | None:
        with self._lock:
            actual = self._datos.get(revision_id)
            if actual is None:
                return None
            actual.estado = estado
            actual.resuelto_por = usuario
            actual.resuelto_en = datetime.now(UTC)
            if valor is not None:
                actual.valor_propuesto = valor
            return deepcopy(actual)


class ImportacionesMemoria:
    """Trabajos de ingesta con su checkpoint."""

    def __init__(self) -> None:
        self._datos: dict[UUID, Importacion] = {}
        self._lock = RLock()

    def crear(self, importacion: Importacion) -> Importacion:
        with self._lock:
            self._datos[importacion.id] = importacion
            return importacion.model_copy()

    def obtener(self, importacion_id: UUID) -> Importacion | None:
        with self._lock:
            importacion = self._datos.get(importacion_id)
            return importacion.model_copy() if importacion else None

    def actualizar(self, importacion_id: UUID, cambios: dict[str, object]) -> Importacion | None:
        with self._lock:
            actual = self._datos.get(importacion_id)
            if actual is None:
                return None
            datos = actual.model_dump()
            datos.update(cambios)
            actualizada = Importacion.model_validate(datos)
            self._datos[importacion_id] = actualizada
            return actualizada.model_copy()

    def en_curso(self) -> Importacion | None:
        with self._lock:
            for importacion in self._datos.values():
                if importacion.estado is EstadoImportacion.EN_CURSO:
                    return importacion.model_copy()
        return None
