"""Subida de medios: autorretrato y vídeo de presentación.

El cliente móvil envía el fichero por ``multipart``; el servidor comprueba el
MIME real, los límites del contrato y, en el vídeo, la duración medida con
``ffprobe``. Lo que se guarda es la huella; el binario va al volumen.
"""

from __future__ import annotations

from uuid import UUID

from app.core.errors import ApiError, no_encontrado
from app.core.logging import obtener_logger
from app.modelos.dominio import Personaje
from app.repos.base import RepositorioPersonajes
from app.repos.medios import MIMES_IMAGEN, MIMES_VIDEO, AlmacenMedios
from app.servicios.xml_anuario import ServicioXml

LOGGER = obtener_logger("anuario.medios")


def _mime(cabecera: str | None) -> str:
    """Tipo MIME de la cabecera ``Content-Type`` sin parámetros y en minúsculas."""
    return (cabecera or "").split(";")[0].strip().lower()


class ServicioMedios:
    """Orquesta validación, almacenamiento y referencia en el catálogo."""

    def __init__(
        self,
        repositorio: RepositorioPersonajes,
        almacen: AlmacenMedios,
        xml: ServicioXml | None = None,
    ) -> None:
        """Recibe sus dependencias ya construidas (las crea ``app.contenedor``)."""
        self._repositorio = repositorio
        self._almacen = almacen
        self._xml = xml

    def _personaje(self, personaje_id: UUID) -> Personaje:
        """Ficha del personaje o 404 si no existe."""
        personaje = self._repositorio.obtener(personaje_id)
        if personaje is None:
            raise no_encontrado(f"No existe el personaje {personaje_id}.")
        return personaje

    def guardar_autorretrato(
        self, personaje_id: UUID, contenido: bytes, content_type: str | None
    ) -> Personaje:
        """Valida el tipo (415 si no es imagen), guarda la imagen por huella y la enlaza
        a la ficha.
        """
        self._personaje(personaje_id)
        if _mime(content_type) not in MIMES_IMAGEN:
            raise ApiError(
                "MEDIO_NO_VALIDO",
                "El autorretrato debe ser JPEG, PNG o WebP.",
                415,
            )
        material = self._almacen.guardar_imagen(contenido, "AUTORRETRATO")
        actualizado = self._repositorio.asociar_medio(personaje_id, "AUTORRETRATO", material)
        if actualizado is None:
            raise no_encontrado(f"No existe el personaje {personaje_id}.")
        self._sincronizar_xml(actualizado)
        return actualizado

    def guardar_retrato(
        self, personaje_id: UUID, contenido: bytes, content_type: str | None
    ) -> Personaje:
        """Retrato llegado de PotterDB: mismo formato y límites que el autorretrato.

        El CDN puede anunciar ``application/octet-stream``; en ese caso decide
        Pillow al decodificar, que es la comprobación de verdad.
        """
        self._personaje(personaje_id)
        tipo = _mime(content_type)
        if tipo and tipo not in MIMES_IMAGEN and tipo != "application/octet-stream":
            raise ApiError("MEDIO_NO_VALIDO", f"El retrato no es una imagen admitida ({tipo}).", 415)
        material = self._almacen.guardar_imagen(contenido, "RETRATO")
        actualizado = self._repositorio.asociar_medio(personaje_id, "RETRATO", material)
        if actualizado is None:
            raise no_encontrado(f"No existe el personaje {personaje_id}.")
        self._sincronizar_xml(actualizado)
        LOGGER.info("retrato_guardado", slug=actualizado.slug, sha256=material.sha256)
        return actualizado

    def guardar_video(
        self, personaje_id: UUID, contenido: bytes, content_type: str | None
    ) -> Personaje:
        """Valida el tipo, mide la duración con ffprobe, guarda el vídeo por huella y lo
        enlaza a la ficha.
        """
        self._personaje(personaje_id)
        if _mime(content_type) not in MIMES_VIDEO:
            raise ApiError("MEDIO_NO_VALIDO", "El vídeo debe ser MP4 (H.264/AAC).", 415)
        material = self._almacen.guardar_video(contenido)
        actualizado = self._repositorio.asociar_medio(personaje_id, "VIDEO", material)
        if actualizado is None:
            raise no_encontrado(f"No existe el personaje {personaje_id}.")
        self._sincronizar_xml(actualizado)
        LOGGER.info(
            "video_asociado",
            slug=actualizado.slug,
            duracion_s=material.duracion_s,
            sha256=material.sha256,
        )
        return actualizado

    def _sincronizar_xml(self, personaje: Personaje) -> None:
        """Refresca la identidad del documento XML tras el cambio, si hay base XML."""
        if self._xml is not None:
            self._xml.sincronizar(personaje)
