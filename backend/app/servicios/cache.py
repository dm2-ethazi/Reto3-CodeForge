"""Caché binaria sin conexión (contrato 4.5).

El sobre se genera desde PostgreSQL, se completa con la ficha editorial de BaseX
y se guarda en ``datos/exportaciones``. Es desechable: se puede borrar y volver a
descargar, y nunca entra en las copias de seguridad.
"""

from __future__ import annotations

from datetime import UTC, datetime
from pathlib import Path
from typing import cast

from app.core.config import Ajustes
from app.core.errors import ApiError
from app.core.logging import obtener_logger
from app.modelos.dominio import CacheEstado, Personaje
from app.repos.base import RepositorioPersonajes
from app.servicios.binario import desempaquetar, empaquetar_catalogo, huella
from app.servicios.xml_anuario import ServicioXml

LOGGER = obtener_logger("anuario.cache")


class ServicioCache:
    """Construye el ``.anu`` y su resumen de estado."""

    def __init__(
        self,
        personajes: RepositorioPersonajes,
        xml: ServicioXml,
        ajustes: Ajustes,
    ) -> None:
        """Recibe sus dependencias ya construidas (las crea ``app.contenedor``)."""
        self._personajes = personajes
        self._xml = xml
        self._ajustes = ajustes

    def _con_editorial(self) -> list[Personaje]:
        """Catálogo completo con la editorial de BaseX; si BaseX falla, la ficha va sin
        ella.
        """
        catalogo: list[Personaje] = []
        for personaje in self._personajes.todas():
            try:
                editorial = self._xml.leer_editorial(personaje.slug)
            except ApiError:  # sin BaseX se sirve la ficha sin editorial
                editorial = None
            catalogo.append(personaje.model_copy(update={"editorial": editorial}))
        return catalogo

    def construir(self) -> tuple[bytes, CacheEstado]:
        """Genera el sobre y lo deja en disco para la demo y las capturas."""
        catalogo = self._con_editorial()
        fechas = [personaje.actualizado_en for personaje in catalogo]
        fechas += [
            personaje.editorial.revision_fecha
            for personaje in catalogo
            if personaje.editorial and personaje.editorial.revision_fecha
        ]
        generado = max(fechas) if fechas else datetime.now(UTC)
        contenido = empaquetar_catalogo(catalogo, generado_en=generado)
        sobre = desempaquetar(contenido)
        estado = CacheEstado(
            version=int(cast(int, sobre["version"])),
            generado_en=datetime.fromisoformat(str(sobre["generadoEn"])),
            total=int(cast(int, sobre["total"])),
            sha256=str(sobre["sha256"]),
        )
        destino: Path = self._ajustes.exportaciones_dir
        try:
            destino.mkdir(parents=True, exist_ok=True)
            (destino / "anuario.anu").write_bytes(contenido)
        except OSError as exc:
            LOGGER.warning("cache_no_guardada", detalle=type(exc).__name__)
        LOGGER.info("cache_generada", total=estado.total, sha256=estado.sha256)
        return contenido, estado

    def etag(self, contenido: bytes) -> str:
        """``ETag`` HTTP del sobre: su SHA-256 entre comillas."""
        return f'"{huella(contenido)}"'
