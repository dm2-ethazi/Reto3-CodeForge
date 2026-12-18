"""Modelo canónico del anuario.

Los nombres en castellano son los del contrato y del DDL; la API los publica en
camelCase (``longitudCm``, ``nombreLugar``, ``actualizadoEn``) mediante el
generador de alias, tal como muestra el anexo B.
"""

from __future__ import annotations

from datetime import UTC, date, datetime
from enum import StrEnum
from typing import Any
from uuid import UUID, uuid4

from pydantic import BaseModel, ConfigDict, Field, field_validator
from pydantic.alias_generators import to_camel


class Casa(StrEnum):
    """Dominio cerrado de casas: el SGBD aplica la misma lista con un DOMAIN."""

    GRYFFINDOR = "Gryffindor"
    SLYTHERIN = "Slytherin"
    RAVENCLAW = "Ravenclaw"
    HUFFLEPUFF = "Hufflepuff"
    SIN_CASA = "Sin casa"

    @classmethod
    def _missing_(cls, valor: object) -> Casa | None:
        """Acepta «SinCasa», la forma sin espacio que usa el cliente."""
        if isinstance(valor, str) and valor.replace(" ", "").replace("_", "").casefold() == (
            "sincasa"
        ):
            return cls.SIN_CASA
        return None


class Rol(StrEnum):
    """Roles de acceso: visitante lee, auror escribe medios, admin lo controla todo."""

    VISITANTE = "VISITANTE"
    AUROR = "AUROR"
    ADMIN = "ADMIN"


class ModeloAnuario(BaseModel):
    """Base con alias camelCase y lectura por nombre original."""

    model_config = ConfigDict(
        alias_generator=to_camel,
        populate_by_name=True,
        str_strip_whitespace=True,
    )


class Varita(ModeloAnuario):
    """Tipo compuesto del SGBD: siempre se lee junto al personaje."""

    madera: str | None = Field(default=None, max_length=40)
    nucleo: str | None = Field(default=None, max_length=60)
    longitud_cm: float | None = Field(default=None, ge=0, le=50)

    @field_validator("madera", "nucleo", mode="before")
    @classmethod
    def _vacio_a_nulo(cls, valor: object) -> object:
        """Convierte las cadenas vacías en ``None`` antes de validar (nunca se guarda
        '').
        """
        if isinstance(valor, str) and not valor.strip():
            return None
        return valor

    def util(self) -> bool:
        """Una varita sin ningún dato útil no se guarda como objeto vacío."""
        return any(valor is not None for valor in (self.madera, self.nucleo, self.longitud_cm))


class UbicacionMuggle(ModeloAnuario):
    """Lugar favorito en una ciudad muggle, con coordenadas redondeadas a 6 decimales."""

    latitud: float = Field(ge=-90, le=90)
    longitud: float = Field(ge=-180, le=180)
    nombre_lugar: str = Field(min_length=1, max_length=100)

    @field_validator("latitud", "longitud")
    @classmethod
    def _redondear(cls, valor: float) -> float:
        """Redondea a 6 decimales, la precisión de ``NUMERIC(9,6)`` en PostgreSQL."""
        return round(valor, 6)


class Medios(ModeloAnuario):
    """Referencias por huella SHA-256; el binario vive en el volumen de datos."""

    retrato: str | None = None
    video: str | None = None
    autorretrato: str | None = None


class Editorial(ModeloAnuario):
    """Contenido editorial del anuario: vive en BaseX, no en PostgreSQL.

    La biografía se guarda como párrafos y las listas tal cual, para que el
    documento XML conserve la jerarquía que no encaja en columnas.
    """

    biografia: list[str] = Field(default_factory=list)
    citas: list[str] = Field(default_factory=list)
    curiosidades: list[str] = Field(default_factory=list)
    etiquetas: list[str] = Field(default_factory=list)
    revision_usuario: str | None = None
    revision_fecha: datetime | None = None


class EditorialEntrada(ModeloAnuario):
    """Cuerpo del PUT editorial: sin sello de revisión, que lo pone el servidor."""

    biografia: list[str] = Field(default_factory=list)
    citas: list[str] = Field(default_factory=list)
    curiosidades: list[str] = Field(default_factory=list)
    etiquetas: list[str] = Field(default_factory=list)


class Personaje(ModeloAnuario):
    """Ficha completa del anuario: la unidad que comparten SQL, XML, CSV y binario."""

    id: UUID = Field(default_factory=uuid4)
    slug: str = Field(min_length=1, max_length=80)
    nombre: str = Field(min_length=1, max_length=120)
    casa: Casa = Casa.SIN_CASA
    rol: str | None = Field(default=None, max_length=40)
    anio_nacimiento: int | None = Field(default=None, ge=1000, le=2026)
    # Fecha completa y lugar: se normalizan del texto libre de PotterDB.
    fecha_nacimiento: date | None = None
    lugar_nacimiento: str | None = Field(default=None, max_length=120)
    pais_nacimiento: str | None = Field(default=None, max_length=60)
    alias: list[str] = Field(default_factory=list)
    varita: Varita | None = None
    ubicacion_muggle: UbicacionMuggle | None = None
    # Perfil: cada dato de PotterDB en su campo, no dentro de una descripción.
    especie: str | None = Field(default=None, max_length=60)
    genero: str | None = Field(default=None, max_length=40)
    linaje: str | None = Field(default=None, max_length=40)
    patronus: str | None = Field(default=None, max_length=60)
    animagus: str | None = Field(default=None, max_length=60)
    # Trazabilidad: identificador de la ficha original en PotterDB.
    origen_id: UUID | None = None
    medios: Medios = Field(default_factory=Medios)
    creado_en: datetime = Field(default_factory=lambda: datetime.now(UTC))
    actualizado_en: datetime = Field(default_factory=lambda: datetime.now(UTC))

    # Editorial: se lee de BaseX al servir la ficha, nunca se guarda en SQL.
    editorial: Editorial | None = None

    # Internos: no se publican en la API pero se conservan para trazabilidad.
    eliminado: bool = Field(default=False, exclude=True)
    datos_origen: dict[str, Any] = Field(default_factory=dict, exclude=True)
    campos_editados: list[str] = Field(default_factory=list, exclude=True)
    origen_actualizado_en: datetime | None = Field(default=None, exclude=True)


class PersonajeResumen(ModeloAnuario):
    """Fila de listado: lo justo para pintar la rejilla de retratos."""

    id: UUID
    slug: str
    nombre: str
    casa: Casa
    rol: str | None = None
    alias: list[str] = Field(default_factory=list)
    retrato: str | None = None
    actualizado_en: datetime

    @classmethod
    def desde_personaje(cls, personaje: Personaje) -> PersonajeResumen:
        """Proyecta la ficha completa en el resumen que se usa en los listados."""
        return cls(
            id=personaje.id,
            slug=personaje.slug,
            nombre=personaje.nombre,
            casa=personaje.casa,
            rol=personaje.rol,
            alias=list(personaje.alias),
            retrato=personaje.medios.retrato,
            actualizado_en=personaje.actualizado_en,
        )


class Pagina(ModeloAnuario):
    """Respuesta paginada con los nombres del contrato 5.1."""

    total: int
    pagina: int
    tamano: int
    paginas: int
    elementos: list[PersonajeResumen]


class PersonajeAlta(ModeloAnuario):
    """Cuerpo de alta. El slug es opcional: si falta se deriva del nombre."""

    nombre: str = Field(min_length=1, max_length=120)
    slug: str | None = Field(default=None, max_length=80)
    casa: Casa = Casa.SIN_CASA
    rol: str | None = Field(default=None, max_length=40)
    anio_nacimiento: int | None = Field(default=None, ge=1000, le=2026)
    fecha_nacimiento: date | None = None
    lugar_nacimiento: str | None = Field(default=None, max_length=120)
    pais_nacimiento: str | None = Field(default=None, max_length=60)
    alias: list[str] = Field(default_factory=list)
    varita: Varita | None = None
    ubicacion_muggle: UbicacionMuggle | None = None
    especie: str | None = Field(default=None, max_length=60)
    genero: str | None = Field(default=None, max_length=40)
    linaje: str | None = Field(default=None, max_length=40)
    patronus: str | None = Field(default=None, max_length=60)
    animagus: str | None = Field(default=None, max_length=60)


class PersonajeParche(ModeloAnuario):
    """Modificación parcial: solo se tocan los campos enviados."""

    nombre: str | None = Field(default=None, min_length=1, max_length=120)
    casa: Casa | None = None
    rol: str | None = Field(default=None, max_length=40)
    anio_nacimiento: int | None = Field(default=None, ge=1000, le=2026)
    fecha_nacimiento: date | None = None
    lugar_nacimiento: str | None = Field(default=None, max_length=120)
    pais_nacimiento: str | None = Field(default=None, max_length=60)
    alias: list[str] | None = None
    varita: Varita | None = None
    ubicacion_muggle: UbicacionMuggle | None = None
    especie: str | None = Field(default=None, max_length=60)
    genero: str | None = Field(default=None, max_length=40)
    linaje: str | None = Field(default=None, max_length=40)
    patronus: str | None = Field(default=None, max_length=60)
    animagus: str | None = Field(default=None, max_length=60)


class UbicacionEntrada(ModeloAnuario):
    """Cuerpo del PUT de geolocalización muggle."""

    latitud: float = Field(ge=-90, le=90)
    longitud: float = Field(ge=-180, le=180)
    nombre_lugar: str = Field(min_length=1, max_length=100)


class Usuario(ModeloAnuario):
    """Cuenta de la API. El hash nunca se serializa."""

    id: UUID = Field(default_factory=uuid4)
    correo: str = Field(min_length=3, max_length=120)
    rol: Rol
    hash_clave: str = Field(exclude=True)
    creado_en: datetime = Field(default_factory=lambda: datetime.now(UTC))


class TokenEntrada(ModeloAnuario):
    """Credenciales del login."""

    correo: str = Field(min_length=3, max_length=120)
    clave: str = Field(min_length=1, max_length=128)


class TokenRespuesta(BaseModel):
    """Respuesta estándar OAuth2 para que la usen los tres clientes."""

    # Sin alias camelCase: los clientes esperan los nombres OAuth2 habituales.
    model_config = ConfigDict(str_strip_whitespace=True)

    access_token: str
    token_type: str = "bearer"
    expires_in: int
    rol: Rol
    correo: str


class Perfil(ModeloAnuario):
    """Perfil del token actual (``GET /auth/yo``)."""

    id: UUID
    correo: str
    rol: Rol


class EstadoImportacion(StrEnum):
    """Estado de una importación registrada: en curso, terminada bien o con error."""
    EN_CURSO = "EN_CURSO"
    OK = "OK"
    ERROR = "ERROR"


class Importacion(ModeloAnuario):
    """Trabajo de ingesta con su checkpoint reanudable."""

    id: UUID = Field(default_factory=uuid4)
    iniciada_en: datetime = Field(default_factory=lambda: datetime.now(UTC))
    finalizada_en: datetime | None = None
    ultima_pagina: int = 0
    registros: int = 0
    descartados: int = 0
    estado: EstadoImportacion = EstadoImportacion.EN_CURSO
    mensaje: str | None = None


class Candidato(ModeloAnuario):
    """Coincidencia de búsqueda cuando PotterDB devuelve más de una ficha."""

    slug: str
    nombre: str


class ImportacionSolicitud(ModeloAnuario):
    """Petición de relleno puntual: un slug o una búsqueda, nunca un volcado."""

    slug: str | None = Field(default=None, max_length=80)
    busqueda: str | None = Field(default=None, max_length=120)
    casa: Casa | None = None
    maximo: int = Field(default=20, ge=1, le=20)
    forzar_origen: bool = False


class MotivoRevision(StrEnum):
    """Por qué un valor de PotterDB no se pudo normalizar sin dudas."""

    DESCONOCIDO = "DESCONOCIDO"
    AMBIGUO = "AMBIGUO"
    FUERA_DE_RANGO = "FUERA_DE_RANGO"
    SOBRE_LIMITE = "SOBRE_LIMITE"
    FORMATO = "FORMATO"
    APROXIMADO = "APROXIMADO"


class EstadoRevision(StrEnum):
    """Ciclo de vida de un dato pendiente de revisión humana."""

    PENDIENTE = "PENDIENTE"
    ACEPTADO = "ACEPTADO"
    DESCARTADO = "DESCARTADO"


class Pendiente(ModeloAnuario):
    """Valor dudoso guardado para que una persona decida qué hacer con él."""

    id: UUID = Field(default_factory=uuid4)
    personaje_id: UUID
    campo: str = Field(min_length=1, max_length=40)
    valor_origen: str | None = None
    valor_propuesto: str | None = None
    motivo: MotivoRevision = MotivoRevision.FORMATO
    sugerencias: list[str] = Field(default_factory=list)
    estado: EstadoRevision = EstadoRevision.PENDIENTE
    resuelto_por: str | None = None
    resuelto_en: datetime | None = None
    creado_en: datetime = Field(default_factory=lambda: datetime.now(UTC))


class RevisionResumen(ModeloAnuario):
    """Pendiente tal como viaja en el informe de importación."""

    id: UUID
    campo: str
    valor_origen: str | None = None
    valor_propuesto: str | None = None
    motivo: MotivoRevision
    sugerencias: list[str] = Field(default_factory=list)

    @classmethod
    def desde_pendiente(cls, pendiente: Pendiente) -> RevisionResumen:
        """Proyecta un dato pendiente en la forma que devuelve la API de revisiones."""
        return cls(
            id=pendiente.id,
            campo=pendiente.campo,
            valor_origen=pendiente.valor_origen,
            valor_propuesto=pendiente.valor_propuesto,
            motivo=pendiente.motivo,
            sugerencias=list(pendiente.sugerencias),
        )


class AccionRevision(StrEnum):
    """Decisión del revisor sobre un pendiente."""

    ACEPTAR = "ACEPTAR"
    DESCARTAR = "DESCARTAR"


class RevisionDecision(ModeloAnuario):
    """Cuerpo del PATCH: aceptar con el valor escrito o descartar."""

    accion: AccionRevision
    valor: str | None = Field(default=None, max_length=4000)


class RevisionAplicada(ModeloAnuario):
    """Resultado de resolver un pendiente: el pendiente y la ficha tocada."""

    revision: Pendiente
    personaje: Personaje | None = None


class ImportacionResultado(ModeloAnuario):
    """Informe de la importación: qué entró, qué se actualizó y qué se conservó."""

    importados: int = 0
    actualizados: int = 0
    conservados: int = 0
    reutilizados: int = 0
    descartados: int = 0
    origen: str = "potterdb"
    # Fichas que ya existían con campos editados a mano y no se pisaron.
    editados: int = 0
    candidatos: list[Candidato] | None = None
    pendientes: list[RevisionResumen] = Field(default_factory=list)
    # Ficha resultante: el cliente la abre sin tener que buscarla otra vez.
    personaje_id: UUID | None = None


class CacheEstado(ModeloAnuario):
    """Resumen del sobre binario que consulta el cliente sin conexión."""

    version: int
    generado_en: datetime
    total: int
    sha256: str


class FiltroPersonajes(ModeloAnuario):
    """Filtros ya validados que recibe el repositorio."""

    q: str | None = None
    casa: Casa | None = None
    rol: str | None = None
    orden: str = "nombre"
    pagina: int = 1
    tamano: int = 20
