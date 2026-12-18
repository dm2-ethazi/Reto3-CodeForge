"""Revisión humana de los datos dudosos de la importación.

Un valor que PotterDB entrega de forma ambigua, fuera de rango o incompleta no
se pierde: la ficha se guarda con el valor seguro y el original queda en
``revision_pendiente``. Aquí se acepta una propuesta (o el texto que escribe la
persona) y se aplica al personaje con las mismas reglas que el resto de la API.
"""

from __future__ import annotations

import re
from datetime import date
from uuid import UUID

from app.core.errors import ApiError, no_encontrado, validacion
from app.core.logging import obtener_logger
from app.core.texto import normalizar_alias
from app.modelos.dominio import (
    AccionRevision,
    Casa,
    EstadoRevision,
    Pendiente,
    PersonajeParche,
    RevisionAplicada,
    RevisionDecision,
    Varita,
)
from app.repos.base import RepositorioRevisiones
from app.servicios.normalizador import ESPECIES, PAISES
from app.servicios.personajes import ServicioPersonajes

LOGGER = obtener_logger("anuario.revision")

_CASAS = {casa.value.casefold(): casa for casa in Casa}
_ROLES = ("Estudiante", "Profesor", "Personal")
ALIAS_MAXIMO = 10
ALIAS_LARGO = 60
LUGAR_MAXIMO = 120
# Longitud máxima de cada dato del perfil, la misma que el modelo.
LIMITES_PERFIL = {
    "especie": 60,
    "genero": 40,
    "linaje": 40,
    "patronus": 60,
    "animagus": 60,
}


class ServicioRevision:
    """Lista los pendientes y aplica la decisión de quien revisa."""

    def __init__(
        self,
        repositorio: RepositorioRevisiones,
        personajes: ServicioPersonajes,
    ) -> None:
        """Recibe sus dependencias ya construidas (las crea ``app.contenedor``)."""
        self._repositorio = repositorio
        self._personajes = personajes

    def listar(
        self,
        personaje_slug: str | None = None,
        estado: EstadoRevision | None = None,
    ) -> list[Pendiente]:
        """Revisiones filtradas por slug del personaje y estado."""
        personaje_id: UUID | None = None
        if personaje_slug:
            personaje_id = self._personajes.obtener_por_slug(personaje_slug).id
        return self._repositorio.listar(personaje_id, estado)

    def resolver(
        self,
        revision_id: UUID,
        decision: RevisionDecision,
        usuario: str,
    ) -> RevisionAplicada:
        """Acepta (aplicando el valor a la ficha) o descarta un dato; 409 si ya estaba
        resuelto.
        """
        pendiente = self._repositorio.obtener(revision_id)
        if pendiente is None:
            raise no_encontrado(f"No existe el dato pendiente {revision_id}.")
        if pendiente.estado is not EstadoRevision.PENDIENTE:
            raise ApiError(
                "REVISION_YA_RESUELTA",
                "Este dato ya se revisó; no se puede volver a decidir.",
                409,
            )

        personaje = None
        if decision.accion is AccionRevision.ACEPTAR:
            valor = (decision.valor or "").strip() or (pendiente.valor_propuesto or "").strip()
            if not valor:
                raise validacion("Escribe un valor para normalizar el dato pendiente.")
            parche, canonico = self._parche(pendiente, valor)
            personaje = self._personajes.actualizar(pendiente.personaje_id, parche)
            pendiente = self._repositorio.resolver(
                revision_id, EstadoRevision.ACEPTADO, canonico, usuario
            )
        else:
            pendiente = self._repositorio.resolver(
                revision_id, EstadoRevision.DESCARTADO, None, usuario
            )
        assert pendiente is not None
        LOGGER.info(
            "revision_resuelta",
            campo=pendiente.campo,
            estado=pendiente.estado.value,
            personaje_id=str(pendiente.personaje_id),
        )
        return RevisionAplicada(revision=pendiente, personaje=personaje)

    # --- Validación por campo ---------------------------------------------
    def _parche(self, pendiente: Pendiente, valor: str) -> tuple[PersonajeParche, str]:
        """Convierte el texto revisado en el parche que entiende el catálogo."""
        campo = pendiente.campo
        texto = valor.strip()

        if campo == "nombre":
            if not 2 <= len(texto) <= 80:
                raise validacion("El nombre es obligatorio y debe tener entre 2 y 80 caracteres.")
            return PersonajeParche(nombre=texto), texto

        if campo == "casa":
            casa = _CASAS.get(texto.casefold())
            if casa is None:
                raise validacion(
                    "Casa no válida: usa Gryffindor, Slytherin, Ravenclaw, Hufflepuff o Sin casa."
                )
            return PersonajeParche(casa=casa), casa.value

        if campo == "rol":
            canonico = next((rol for rol in _ROLES if rol.casefold() == texto.casefold()), None)
            if canonico is None:
                raise validacion("Rol no válido: usa Estudiante, Profesor o Personal.")
            return PersonajeParche(rol=canonico), canonico

        if campo == "anioNacimiento":
            if not texto:
                return PersonajeParche(anio_nacimiento=None), ""
            # PotterDB mezcla fechas y rangos: se leen las cifras de cuatro
            # dígitos y, si hay más de un año, la persona tiene que elegir uno.
            anios = sorted(
                {
                    int(trozo)
                    for trozo in re.findall(r"\d{4}", texto)
                    if 1000 <= int(trozo) <= 2026
                }
            )
            if len(anios) > 1:
                raise validacion(
                    "El año de nacimiento guarda un solo año: elige uno, por ejemplo "
                    f"{anios[0]}."
                )
            if not anios:
                raise validacion("El año de nacimiento debe estar entre 1000 y 2026.")
            return PersonajeParche(anio_nacimiento=anios[0]), str(anios[0])

        if campo == "fechaNacimiento":
            if not texto:
                return PersonajeParche(fecha_nacimiento=None), ""
            try:
                fecha = date.fromisoformat(texto)
            except ValueError as exc:
                raise validacion(
                    "La fecha de nacimiento debe escribirse como aaaa-mm-dd."
                ) from exc
            return PersonajeParche(fecha_nacimiento=fecha), fecha.isoformat()

        if campo == "lugarNacimiento":
            if len(texto) > LUGAR_MAXIMO:
                raise validacion(
                    f"El lugar de nacimiento no puede superar los {LUGAR_MAXIMO} caracteres."
                )
            return PersonajeParche(lugar_nacimiento=texto or None), texto

        if campo == "paisNacimiento":
            pais = next(
                (valor for valor in PAISES.values() if valor.casefold() == texto.casefold()),
                None,
            )
            if pais is None:
                raise validacion(
                    "País no válido: usa uno de los países admitidos, por ejemplo Reino Unido."
                )
            return PersonajeParche(pais_nacimiento=pais), pais

        if campo == "alias":
            nuevos = normalizar_alias([valor])
            if not nuevos:
                raise validacion("El alias no puede estar vacío.")
            if any(len(nombre) > ALIAS_LARGO for nombre in nuevos):
                raise validacion("Cada alias puede tener 60 caracteres como máximo.")
            # El alias corregido se suma a los que ya tiene la ficha, no los
            # sustituye; si la lista está llena, deja sitio el último de la cola.
            actual = self._personajes.obtener(pendiente.personaje_id)
            fusion = normalizar_alias([*(actual.alias or []), *nuevos])
            if len(fusion) > ALIAS_MAXIMO:
                fusion = fusion[: ALIAS_MAXIMO - len(nuevos)] + nuevos
            return PersonajeParche(alias=fusion), "|".join(nuevos)

        if campo in ("varitaMadera", "varitaNucleo"):
            actual = self._personajes.obtener(pendiente.personaje_id)
            varita = actual.varita or Varita()
            if campo == "varitaMadera":
                if len(texto) > 40:
                    raise validacion("La madera de la varita no puede superar los 40 caracteres.")
                varita = varita.model_copy(update={"madera": texto or None})
            else:
                if len(texto) > 60:
                    raise validacion("El núcleo de la varita no puede superar los 60 caracteres.")
                varita = varita.model_copy(update={"nucleo": texto or None})
            return PersonajeParche(varita=varita), texto

        if campo == "varitaLongitudCm":
            actual = self._personajes.obtener(pendiente.personaje_id)
            varita = actual.varita or Varita()
            try:
                numero = float(texto.replace(",", "."))
            except ValueError as exc:
                raise validacion("La longitud de la varita debe estar entre 10 y 40 cm.") from exc
            if not 10 <= numero <= 40:
                raise validacion("La longitud de la varita debe estar entre 10 y 40 cm.")
            varita = varita.model_copy(update={"longitud_cm": round(numero, 1)})
            return PersonajeParche(varita=varita), f"{numero:g}"

        if campo == "especie":
            especie = ESPECIES.get(texto.casefold()) if texto else None
            if texto and especie is None:
                raise validacion(
                    "Especie no válida: usa una de las admitidas, por ejemplo Humano."
                )
            return PersonajeParche(especie=especie), especie or ""

        if campo in LIMITES_PERFIL:
            if len(texto) > LIMITES_PERFIL[campo]:
                raise validacion(
                    f"El campo «{campo}» no puede superar los {LIMITES_PERFIL[campo]} caracteres."
                )
            return _parche_perfil(campo, texto or None), texto

        if campo == "origenId":
            try:
                UUID(texto)
            except ValueError as exc:
                raise validacion("El identificador de origen debe ser un UUID.") from exc
            # Es trazabilidad: se anota la decisión, no se toca la ficha.
            return PersonajeParche(), texto

        raise validacion(f"El campo «{campo}» no se puede normalizar desde aquí.")


def _parche_perfil(campo: str, texto: str | None) -> PersonajeParche:
    """Parche de un dato del perfil, campo a campo y sin construir por nombre."""
    if campo == "especie":
        return PersonajeParche(especie=texto)
    if campo == "genero":
        return PersonajeParche(genero=texto)
    if campo == "linaje":
        return PersonajeParche(linaje=texto)
    if campo == "patronus":
        return PersonajeParche(patronus=texto)
    return PersonajeParche(animagus=texto)
