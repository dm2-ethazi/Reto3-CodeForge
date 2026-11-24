"""Ingesta de PotterDB.

Estrategia (contrato 6.1): se sigue ``links.next``, con tres reintentos y espera
creciente ante 429 o 5xx, como máximo una petición por segundo, una sola
importación activa y checkpoint por página. Repetir la importación no duplica:
el UPSERT va por slug y no pisa medios ni ubicación del anuario.
"""

from __future__ import annotations

import time
from collections.abc import Iterator
from datetime import UTC, datetime
from pathlib import Path
from typing import Any
from uuid import UUID

import httpx

from app.core.config import Ajustes
from app.core.errors import ApiError, no_encontrado
from app.core.logging import obtener_logger
from app.modelos.dominio import EstadoImportacion, Importacion, Personaje
from app.repos.base import RepositorioImportaciones, RepositorioPersonajes
from app.servicios.binario import empaquetar_catalogo
from app.servicios.normalizador import normalizar
from app.servicios.xml_anuario import ServicioXml

LOGGER = obtener_logger("anuario.importacion")

CABECERAS = {"User-Agent": "AnuarioHogwarts/0.1 (Reto 3)"}


class ClientePotterDB:
    """Cliente HTTP de PotterDB con reintentos, ritmo y paginación."""

    def __init__(self, ajustes: Ajustes, cliente: httpx.Client | None = None) -> None:
        self._ajustes = ajustes
        self._cliente = cliente or httpx.Client(timeout=20.0)

    def _leer(self, url: str) -> dict[str, Any]:
        ultimo_error = ""
        for intento in range(1, self._ajustes.potterdb_reintentos + 1):
            try:
                respuesta = self._cliente.get(url, headers=CABECERAS)
            except httpx.HTTPError as exc:
                ultimo_error = type(exc).__name__
            else:
                if respuesta.status_code < 400:
                    return respuesta.json()
                ultimo_error = f"HTTP {respuesta.status_code}"
                if respuesta.status_code != 429 and respuesta.status_code < 500:
                    break
            if intento < self._ajustes.potterdb_reintentos:
                espera = 2 ** (intento - 1)
                LOGGER.warning("potterdb_reintento", intento=intento, espera_s=espera, motivo=ultimo_error)
                time.sleep(espera)
        raise ApiError(
            "IMPORTACION_ERROR",
            f"PotterDB no respondió correctamente ({ultimo_error}).",
            502,
        )

    def paginas(self) -> Iterator[tuple[int, list[dict[str, Any]]]]:
        """Recorre las páginas y entrega ``(número, registros)``."""
        tamano = self._ajustes.potterdb_tamano_pagina
        url: str | None = f"{self._ajustes.potterdb_url}/characters?page[size]={tamano}"
        numero = 0
        while url:
            numero += 1
            if numero > 1 and self._ajustes.potterdb_pausa_s > 0:
                time.sleep(self._ajustes.potterdb_pausa_s)
            datos = self._leer(url)
            yield numero, [item for item in datos.get("data") or [] if isinstance(item, dict)]
            if self._ajustes.potterdb_max_paginas and numero >= self._ajustes.potterdb_max_paginas:
                return
            siguiente = (datos.get("links") or {}).get("next")
            url = siguiente if isinstance(siguiente, str) and siguiente else None


class ServicioImportacion:
    """Crea el trabajo, lo ejecuta en segundo plano y guarda el checkpoint."""

    def __init__(
        self,
        repositorio: RepositorioPersonajes,
        importaciones: RepositorioImportaciones,
        xml: ServicioXml,
        cliente: ClientePotterDB,
        ajustes: Ajustes,
    ) -> None:
        self._repositorio = repositorio
        self._importaciones = importaciones
        self._xml = xml
        self._cliente = cliente
        self._ajustes = ajustes

    def lanzar(self) -> Importacion:
        """Registra el trabajo; el endpoint lo pone en segundo plano."""
        if self._importaciones.en_curso() is not None:
            raise ApiError(
                "IMPORTACION_EN_CURSO",
                "Ya hay una importación en curso; espera a que termine.",
                409,
            )
        importacion = self._importaciones.crear(Importacion())
        LOGGER.info("importacion_lanzada", importacion=importacion.id)
        return importacion

    def estado(self, importacion_id: UUID) -> Importacion:
        importacion = self._importaciones.obtener(importacion_id)
        if importacion is None:
            raise no_encontrado(f"No existe la importación {importacion_id}.")
        return importacion

    def ejecutar(self, importacion_id: UUID) -> Importacion:
        """Recorre PotterDB página a página guardando el checkpoint."""
        registros = 0
        descartados = 0
        ultima_pagina = 0
        estado = EstadoImportacion.OK
        mensaje: str | None = None
        inicio = time.perf_counter()
        try:
            for pagina, items in self._cliente.paginas():
                for item in items:
                    personaje, motivo = normalizar(item)
                    if personaje is None:
                        descartados += 1
                        LOGGER.warning("registro_descartado", pagina=pagina, motivo=motivo)
                        continue
                    self._repositorio.upsert_importado(personaje)
                    self._sincronizar_xml(personaje)
                    registros += 1
                ultima_pagina = pagina
                self._importaciones.actualizar(
                    importacion_id,
                    {
                        "ultima_pagina": ultima_pagina,
                        "registros": registros,
                        "descartados": descartados,
                    },
                )
                LOGGER.info(
                    "importacion_pagina",
                    importacion=importacion_id,
                    pagina=pagina,
                    registros=registros,
                    descartados=descartados,
                )
        except ApiError as exc:
            estado = EstadoImportacion.ERROR
            mensaje = exc.mensaje
            LOGGER.error("importacion_error", importacion=importacion_id, mensaje=exc.mensaje)
        except Exception as exc:  # noqa: BLE001 - el trabajo debe cerrar su estado
            estado = EstadoImportacion.ERROR
            mensaje = "Error inesperado durante la importación."
            LOGGER.error(
                "importacion_error_inesperado",
                importacion=importacion_id,
                excepcion=type(exc).__name__,
            )

        finalizada = self._importaciones.actualizar(
            importacion_id,
            {
                "ultima_pagina": ultima_pagina,
                "registros": registros,
                "descartados": descartados,
                "estado": estado,
                "mensaje": mensaje,
                "finalizada_en": datetime.now(UTC),
            },
        )
        self._guardar_instantanea()
        LOGGER.info(
            "importacion_finalizada",
            importacion=importacion_id,
            estado=estado.value,
            paginas=ultima_pagina,
            registros=registros,
            descartados=descartados,
            ms=int((time.perf_counter() - inicio) * 1000),
        )
        return finalizada if finalizada is not None else self.estado(importacion_id)

    # --- Auxiliares --------------------------------------------------------
    def _sincronizar_xml(self, personaje: Personaje) -> None:
        try:
            self._xml.sincronizar(personaje)
        except ApiError as exc:  # el XML no debe tumbar la ingesta completa
            LOGGER.warning("xml_no_sincronizado", slug=personaje.slug, codigo=exc.codigo)

    def _guardar_instantanea(self) -> None:
        """Instantánea binaria del catálogo tras cada importación."""
        try:
            contenido = empaquetar_catalogo(self._repositorio.todas())
            destino: Path = self._ajustes.instantaneas_dir
            destino.mkdir(parents=True, exist_ok=True)
            nombre = f"catalogo-{datetime.now(UTC):%Y%m%dT%H%M%SZ}.msgpack"
            (destino / nombre).write_bytes(contenido)
            LOGGER.info("instantanea_guardada", fichero=nombre, bytes=len(contenido))
        except OSError as exc:
            LOGGER.warning("instantanea_no_guardada", detalle=type(exc).__name__)
