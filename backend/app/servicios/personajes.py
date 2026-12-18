"""Reglas del catálogo del anuario.

El router solo valida la petición HTTP; aquí viven las reglas: slug estable,
normalización de alias, filtros y paginación del contrato, baja lógica y
sincronización del documento XML.
"""

from __future__ import annotations

from typing import Any
from uuid import UUID

from app.core.errors import ApiError, no_encontrado, validacion
from app.core.logging import obtener_logger
from app.core.texto import normalizar_alias, slugify
from app.modelos.dominio import (
    Casa,
    FiltroPersonajes,
    Pagina,
    Personaje,
    PersonajeAlta,
    PersonajeParche,
    PersonajeResumen,
    UbicacionEntrada,
    UbicacionMuggle,
    Varita,
)
from app.repos.base import RepositorioPersonajes
from app.repos.medios import AlmacenMedios
from app.servicios.xml_anuario import ServicioXml

LOGGER = obtener_logger("anuario.personajes")

ORDENES = {
    "nombre",
    "-nombre",
    "casa",
    "-casa",
    "actualizado",
    "-actualizado",
    "reciente",
}
TAMANO_MAXIMO = 100


class ServicioPersonajes:
    """Casos de uso del catálogo."""

    def __init__(
        self,
        repositorio: RepositorioPersonajes,
        xml: ServicioXml | None = None,
        medios: AlmacenMedios | None = None,
    ) -> None:
        """Recibe sus dependencias ya construidas (las crea ``app.contenedor``)."""
        self._repositorio = repositorio
        self._xml = xml
        self._medios = medios

    # --- Consulta ----------------------------------------------------------
    def _filtro(
        self,
        q: str | None,
        casa: Casa | None,
        rol: str | None,
        orden: str,
        pagina: int,
        tamano: int,
    ) -> FiltroPersonajes:
        """Valida los parámetros y devuelve el filtro que entiende el repositorio."""
        if orden not in ORDENES:
            raise validacion(
                f"Orden no admitido: «{orden}». Valores: {', '.join(sorted(ORDENES))}."
            )
        if pagina < 1:
            raise validacion("La página debe ser 1 o mayor.")
        if not 1 <= tamano <= TAMANO_MAXIMO:
            raise validacion(f"El tamaño debe estar entre 1 y {TAMANO_MAXIMO}.")
        return FiltroPersonajes(
            q=q.strip() if q and q.strip() else None,
            casa=casa,
            rol=rol.strip() if rol and rol.strip() else None,
            orden=orden,
            pagina=pagina,
            tamano=tamano,
        )

    def listar(
        self,
        q: str | None = None,
        casa: Casa | None = None,
        rol: str | None = None,
        orden: str = "nombre",
        pagina: int = 1,
        tamano: int = 20,
    ) -> Pagina:
        """Página de fichas resumidas con el total y el número de páginas."""
        filtro = self._filtro(q, casa, rol, orden, pagina, tamano)
        personajes, total = self._repositorio.listar(filtro)
        return Pagina(
            total=total,
            pagina=filtro.pagina,
            tamano=filtro.tamano,
            paginas=max(1, -(-total // filtro.tamano)),
            elementos=[PersonajeResumen.desde_personaje(p) for p in personajes],
        )

    def todos_con_filtro(
        self,
        q: str | None = None,
        casa: Casa | None = None,
        rol: str | None = None,
        orden: str = "nombre",
    ) -> list[Personaje]:
        """Listado sin paginar para CSV, informes y sincronización."""
        filtro = self._filtro(q, casa, rol, orden, 1, 1)
        total = len(self._repositorio.todas())
        personajes, _ = self._repositorio.listar(
            FiltroPersonajes(
                q=filtro.q,
                casa=filtro.casa,
                rol=filtro.rol,
                orden=filtro.orden,
                pagina=1,
                tamano=max(total, 1),
            )
        )
        return personajes

    def obtener(self, personaje_id: UUID) -> Personaje:
        """Ficha completa con su editorial XML; 404 si no existe."""
        personaje = self._repositorio.obtener(personaje_id)
        if personaje is None:
            raise no_encontrado(f"No existe el personaje {personaje_id}.")
        return self._con_editorial(personaje)

    def obtener_por_slug(self, slug: str) -> Personaje:
        """Ficha completa por slug con su editorial XML; 404 si no existe."""
        personaje = self._repositorio.obtener_por_slug(slug)
        if personaje is None:
            raise no_encontrado(f"No existe el personaje «{slug}».")
        return self._con_editorial(personaje)

    # --- Escritura ---------------------------------------------------------
    def crear(self, alta: PersonajeAlta) -> Personaje:
        """Normaliza slug y alias, da de alta la ficha y crea su documento XML."""
        slug = slugify(alta.slug or alta.nombre)
        personaje = Personaje(
            slug=slug,
            nombre=alta.nombre,
            casa=alta.casa,
            rol=alta.rol or None,
            anio_nacimiento=alta.anio_nacimiento,
            fecha_nacimiento=alta.fecha_nacimiento,
            lugar_nacimiento=alta.lugar_nacimiento,
            pais_nacimiento=alta.pais_nacimiento,
            alias=normalizar_alias(alta.alias),
            varita=alta.varita if alta.varita and alta.varita.util() else None,
            ubicacion_muggle=alta.ubicacion_muggle,
            especie=alta.especie,
            genero=alta.genero,
            linaje=alta.linaje,
            patronus=alta.patronus,
            animagus=alta.animagus,
        )
        creado = self._repositorio.insertar(personaje)
        self._sincronizar_xml(creado)
        LOGGER.info("personaje_creado", slug=creado.slug, casa=creado.casa.value)
        return creado

    def actualizar(self, personaje_id: UUID, parche: PersonajeParche) -> Personaje:
        """Aplica solo los campos enviados, normalizados, y sincroniza el XML."""
        cambios: dict[str, Any] = parche.model_dump(exclude_unset=True)
        if not cambios:
            return self.obtener(personaje_id)
        if "alias" in cambios:
            cambios["alias"] = normalizar_alias(cambios["alias"] or [])
        if "varita" in cambios:
            varita = cambios["varita"]
            cambios["varita"] = varita if isinstance(varita, Varita) and varita.util() else None
        if "rol" in cambios and cambios["rol"] is None:
            cambios["rol"] = None
        actualizado = self._repositorio.actualizar(personaje_id, cambios)
        if actualizado is None:
            raise no_encontrado(f"No existe el personaje {personaje_id}.")
        self._sincronizar_xml(actualizado)
        LOGGER.info("personaje_actualizado", slug=actualizado.slug, campos=sorted(cambios))
        return actualizado

    def eliminar(self, personaje_id: UUID) -> None:
        """Baja lógica de la ficha y liberación de sus medios en disco."""
        eliminado = self._repositorio.eliminar(personaje_id)
        if eliminado is None:
            raise no_encontrado(f"No existe el personaje {personaje_id}.")
        self._liberar_medios(eliminado)
        LOGGER.info("personaje_eliminado", slug=eliminado.slug)

    def guardar_ubicacion(self, personaje_id: UUID, entrada: UbicacionEntrada) -> Personaje:
        """Guarda el lugar muggle favorito (tipo compuesto) y sincroniza el XML."""
        self.obtener(personaje_id)
        actualizado = self._repositorio.guardar_ubicacion(
            personaje_id,
            UbicacionMuggle(
                latitud=entrada.latitud,
                longitud=entrada.longitud,
                nombre_lugar=entrada.nombre_lugar,
            ),
        )
        if actualizado is None:
            raise no_encontrado(f"No existe el personaje {personaje_id}.")
        self._sincronizar_xml(actualizado)
        LOGGER.info(
            "ubicacion_muggle_guardada",
            slug=actualizado.slug,
            lugar=entrada.nombre_lugar,
        )
        return actualizado

    # --- Auxiliares --------------------------------------------------------
    def _con_editorial(self, personaje: Personaje) -> Personaje:
        """Añade la ficha editorial de BaseX sin bloquear la consulta principal."""
        if self._xml is None:
            return personaje
        try:
            editorial = self._xml.leer_editorial(personaje.slug)
        except ApiError:
            LOGGER.warning("xml_no_disponible_al_leer", slug=personaje.slug)
            return personaje
        if editorial is None:
            return personaje
        return personaje.model_copy(update={"editorial": editorial})

    def _sincronizar_xml(self, personaje: Personaje) -> None:
        """Refresca la identidad del documento XML, si hay base XML."""
        if self._xml is not None:
            self._xml.sincronizar(personaje)

    def _liberar_medios(self, personaje: Personaje) -> None:
        """Borra los binarios que ya no referencia ningún otro personaje."""
        if self._medios is None:
            return
        referencias = {
            valor.removeprefix("/media/")
            for otro in self._repositorio.todas()
            for valor in (otro.medios.retrato, otro.medios.autorretrato, otro.medios.video)
            if valor
        }
        for referencia in (personaje.medios.retrato, personaje.medios.autorretrato, personaje.medios.video):
            if not referencia:
                continue
            sha = referencia.removeprefix("/media/")
            if sha not in referencias:
                self._medios.eliminar(sha)


def validar_casa(valor: str) -> Casa:
    """Convierte un texto en casa del dominio o falla con 422."""
    try:
        return Casa(valor)
    except ValueError as exc:
        raise ApiError(
            "VALIDACION",
            f"Casa no válida: «{valor}». Valores: {', '.join(c.value for c in Casa)}.",
            422,
        ) from exc
