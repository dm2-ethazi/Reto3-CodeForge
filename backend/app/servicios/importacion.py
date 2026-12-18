"""Relleno puntual desde PotterDB.

El contrato 4.2 descarta el volcado: cada consulta mira primero en PostgreSQL y
solo sale a internet si la ficha pedida no está. Repetir la petición sobre una
ficha existente la reimporta con precedencia por campo, de modo que lo editado
en las apps no se pierde salvo que se pida ``forzarOrigen``.

El retrato de PotterDB llega como enlace: se descarga una vez y se guarda con
el mismo formato que una subida, así que el enlace nunca se persiste.
"""

from __future__ import annotations

import time
from collections.abc import Iterator
from datetime import UTC, datetime
from pathlib import Path
from typing import Any
from urllib.parse import urlparse
from uuid import UUID

import httpx

from app.core.config import Ajustes
from app.core.errors import ApiError, no_encontrado, validacion
from app.core.logging import obtener_logger
from app.modelos.dominio import (
    Candidato,
    EstadoRevision,
    ImportacionResultado,
    ImportacionSolicitud,
    Pendiente,
    Personaje,
    RevisionResumen,
)
from app.repos.base import RepositorioPersonajes, RepositorioRevisiones
from app.servicios.binario import empaquetar_catalogo
from app.servicios.medios import ServicioMedios
from app.servicios.normalizador import normalizar
from app.servicios.xml_anuario import ServicioXml

LOGGER = obtener_logger("anuario.importacion")

CABECERAS = {"User-Agent": "CodeForge-Anuario/1.0 (Reto 3)"}

# El CDN de Fandom (static.wikia.nocookie.net) protege sus imágenes contra el
# hotlink: devuelve 403 a cualquier descarga que no venga del wiki, sea cual sea
# el User-Agent. Con el Referer del wiki la imagen se sirve con normalidad.
REFERENTE_IMAGEN = "https://harrypotter.fandom.com/"
CABECERAS_IMAGEN = {**CABECERAS, "Referer": REFERENTE_IMAGEN}


class ClientePotterDB:
    """Cliente HTTP de PotterDB con reintentos y ritmo limitado."""

    def __init__(self, ajustes: Ajustes, cliente: httpx.Client | None = None) -> None:
        """Cliente HTTP hacia PotterDB con el timeout de los ajustes."""
        self._ajustes = ajustes
        self._cliente = cliente or httpx.Client(timeout=ajustes.potterdb_imagen_timeout_s)

    def _leer(self, url: str, params: dict[str, Any] | None = None) -> dict[str, Any]:
        """GET JSON con reintentos y espera creciente solo ante 429 o 5xx; si se agotan,
        ``UPSTREAM`` 502.
        """
        ultimo_error = ""
        for intento in range(1, self._ajustes.potterdb_reintentos + 1):
            try:
                respuesta = self._cliente.get(url, params=params, headers=CABECERAS)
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
                LOGGER.warning(
                    "potterdb_reintento", intento=intento, espera_s=espera, motivo=ultimo_error
                )
                time.sleep(espera)
        raise ApiError(
            "IMPORTACION_ERROR",
            f"PotterDB no respondió correctamente ({ultimo_error}).",
            502,
        )

    def detalle(self, slug: str) -> dict[str, Any] | None:
        """Ficha concreta por slug; ``None`` si PotterDB no la tiene."""
        try:
            datos = self._leer(f"{self._ajustes.potterdb_url}/characters/{slug}")
        except ApiError as exc:
            if exc.estado == 502 and "HTTP 404" in exc.mensaje:
                return None
            raise
        item = datos.get("data")
        return item if isinstance(item, dict) else None

    def descargar(self, url: str) -> tuple[bytes, str]:
        """Baja el retrato de una ficha con los mismos topes que una subida.

        Solo se aceptan enlaces HTTPS y se corta al pasar de ``imagen_max_bytes``,
        para que una respuesta enorme no llene el volumen del anuario. Devuelve
        los bytes y el MIME que anuncia el CDN.

        La petición lleva el ``Referer`` del wiki porque el CDN de Fandom rechaza
        con 403 las descargas sin él, y el retrato se quedaría sin guardar.
        """
        partes = urlparse(url)
        if partes.scheme != "https" or not partes.netloc:
            raise ApiError(
                "IMPORTACION_ERROR", "El retrato de PotterDB no es un enlace HTTPS.", 502
            )
        trozos: list[bytes] = []
        total = 0
        with self._cliente.stream(
            "GET", url, headers=CABECERAS_IMAGEN, follow_redirects=True
        ) as respuesta:
            if respuesta.status_code >= 400:
                raise ApiError(
                    "IMPORTACION_ERROR",
                    f"PotterDB no sirvió el retrato (HTTP {respuesta.status_code}).",
                    502,
                )
            for trozo in respuesta.iter_bytes():
                total += len(trozo)
                if total > self._ajustes.imagen_max_bytes:
                    raise ApiError(
                        "MEDIO_DEMASIADO_GRANDE",
                        "El retrato de PotterDB supera el límite de la imagen.",
                        413,
                    )
                trozos.append(trozo)
            tipo = (respuesta.headers.get("content-type") or "").split(";")[0].strip().lower()
        return b"".join(trozos), tipo

    def paginas(self) -> Iterator[tuple[int, list[dict[str, Any]]]]:
        """Recorrido completo, solo para el volcado de mantenimiento."""
        tamano = self._ajustes.potterdb_tamano_pagina
        url: str | None = f"{self._ajustes.potterdb_url}/characters"
        params: dict[str, Any] | None = {"page[size]": tamano}
        numero = 0
        while url:
            numero += 1
            if numero > 1 and self._ajustes.potterdb_pausa_s > 0:
                time.sleep(self._ajustes.potterdb_pausa_s)
            datos = self._leer(url, params)
            yield numero, [item for item in datos.get("data") or [] if isinstance(item, dict)]
            if self._ajustes.potterdb_max_paginas and numero >= self._ajustes.potterdb_max_paginas:
                return
            siguiente = (datos.get("links") or {}).get("next")
            url = siguiente if isinstance(siguiente, str) and siguiente else None
            params = None

    def buscar(self, texto: str | None, casa: str | None, maximo: int) -> list[dict[str, Any]]:
        """Búsqueda acotada: como mucho ``maximo`` fichas, nunca paginación."""
        params: dict[str, Any] = {"page[size]": maximo}
        if texto:
            params["filter[name_cont]"] = texto
        if casa:
            params["filter[house_cont]"] = casa
        datos = self._leer(f"{self._ajustes.potterdb_url}/characters", params=params)
        return [item for item in datos.get("data") or [] if isinstance(item, dict)]


class ServicioImportacion:
    """Importa una ficha (o unas pocas) y devuelve el informe del contrato."""

    def __init__(
        self,
        repositorio: RepositorioPersonajes,
        xml: ServicioXml,
        cliente: ClientePotterDB,
        ajustes: Ajustes,
        medios: ServicioMedios | None = None,
        revisiones: RepositorioRevisiones | None = None,
    ) -> None:
        """Recibe sus dependencias ya construidas (las crea ``app.contenedor``)."""
        self._repositorio = repositorio
        self._xml = xml
        self._cliente = cliente
        self._ajustes = ajustes
        self._medios = medios
        self._revisiones = revisiones

    def importar(self, solicitud: ImportacionSolicitud) -> ImportacionResultado:
        """Relleno puntual: por slug guarda una ficha; por búsqueda guarda una o
        devuelve los candidatos sin guardar.
        """
        resultado = ImportacionResultado()
        if solicitud.slug:
            item = self._cliente.detalle(solicitud.slug)
            if item is None:
                raise no_encontrado(f"PotterDB no tiene ninguna ficha con el slug «{solicitud.slug}».")
            self._guardar(item, solicitud.forzar_origen, resultado)
        elif solicitud.busqueda or solicitud.casa:
            items = self._cliente.buscar(solicitud.busqueda, solicitud.casa, solicitud.maximo)
            if not items:
                raise no_encontrado("PotterDB no devolvió ninguna ficha con esos criterios.")
            if len(items) > 1:
                # Varias coincidencias: no se adivina, se devuelven para elegir.
                resultado.candidatos = [
                    Candidato(
                        slug=str((item.get("attributes") or {}).get("slug") or item.get("id") or ""),
                        nombre=str((item.get("attributes") or {}).get("name") or ""),
                    )
                    for item in items
                ]
                return resultado
            self._guardar(items[0], solicitud.forzar_origen, resultado)
        else:
            raise validacion("Indica un slug o una búsqueda; el volcado completo no está expuesto.")

        if resultado.importados or resultado.actualizados or resultado.conservados:
            self._guardar_instantanea()
        LOGGER.info(
            "importacion_puntual",
            importados=resultado.importados,
            actualizados=resultado.actualizados,
            conservados=resultado.conservados,
            reutilizados=resultado.reutilizados,
            descartados=resultado.descartados,
        )
        return resultado

    # --- Auxiliares --------------------------------------------------------
    def _guardar(self, item: dict[str, Any], forzar_origen: bool, resultado: ImportacionResultado) -> None:
        """Normaliza el registro, lo reutiliza si no ha cambiado o hace UPSERT, y apunta
        retrato, XML y revisiones.
        """
        normalizado = normalizar(item)
        personaje = normalizado.personaje
        if personaje is None:
            resultado.descartados += 1
            LOGGER.warning("registro_descartado", motivo=normalizado.motivo)
            return
        existente = self._repositorio.obtener_por_slug(personaje.slug)
        if (
            existente is not None
            and not forzar_origen
            and existente.datos_origen == personaje.datos_origen
        ):
            resultado.reutilizados += 1
            if existente.campos_editados and not forzar_origen:
                # La ficha existe con cambios a mano: el cliente avisa de que no
                # se pisan porque «forzarOrigen» viene apagado.
                resultado.editados += 1
            resultado.personaje_id = existente.id
            self._sincronizar_xml(self._con_retrato(item, existente))
            self._recoger_pendientes(existente.id, resultado)
            return
        estado = self._repositorio.upsert_importado(personaje, forzar_origen=forzar_origen)
        if estado == "creado":
            resultado.importados += 1
        elif estado == "conservado":
            resultado.conservados += 1
            resultado.editados += 1
        else:
            resultado.actualizados += 1
        guardado = self._repositorio.obtener_por_slug(personaje.slug) or personaje
        resultado.personaje_id = guardado.id
        self._anotar_pendientes(normalizado.pendientes, guardado.id)
        self._recoger_pendientes(guardado.id, resultado)
        self._sincronizar_xml(self._con_retrato(item, guardado))

    def _anotar_pendientes(self, pendientes: list[Pendiente], personaje_id: UUID) -> None:
        """Guarda los valores dudosos junto a la ficha; guardar es idempotente."""
        if self._revisiones is None:
            return
        for pendiente in pendientes:
            self._revisiones.guardar(
                pendiente.model_copy(update={"personaje_id": personaje_id})
            )

    def _recoger_pendientes(self, personaje_id: UUID, resultado: ImportacionResultado) -> None:
        """Devuelve al cliente lo que sigue pendiente, también al reimportar."""
        if self._revisiones is None:
            return
        conocidos = {revision.id for revision in resultado.pendientes}
        for pendiente in self._revisiones.listar(personaje_id, EstadoRevision.PENDIENTE):
            if pendiente.id not in conocidos:
                resultado.pendientes.append(RevisionResumen.desde_pendiente(pendiente))
                conocidos.add(pendiente.id)

    def _con_retrato(self, item: dict[str, Any], personaje: Personaje) -> Personaje:
        """Guarda el retrato de PotterDB si el personaje aún no tiene uno.

        El retrato del anuario manda: una foto ya guardada no se pisa. La
        descarga se puede apagar con ``ANUARIO_POTTERDB_IMAGENES`` y nunca tumba
        la importación: si el CDN falla, se registra y la ficha se guarda sin foto.
        """
        if self._medios is None or not self._ajustes.potterdb_imagenes:
            return personaje
        if personaje.medios.retrato:
            return personaje
        atributos = item.get("attributes")
        url = atributos.get("image") if isinstance(atributos, dict) else None
        if not isinstance(url, str) or not url.strip():
            return personaje
        try:
            contenido, tipo = self._cliente.descargar(url.strip())
            return self._medios.guardar_retrato(personaje.id, contenido, tipo)
        except ApiError as exc:
            LOGGER.warning(
                "retrato_no_descargado",
                slug=personaje.slug,
                codigo=exc.codigo,
                detalle=exc.mensaje,
            )
        except (httpx.HTTPError, OSError) as exc:
            LOGGER.warning(
                "retrato_no_descargado", slug=personaje.slug, detalle=type(exc).__name__
            )
        return personaje

    def _sincronizar_xml(self, personaje: Personaje) -> None:
        """Lleva la ficha a BaseX; si falla, solo lo avisa en el log para no tumbar la
        importación.
        """
        try:
            self._xml.sincronizar(personaje)
        except ApiError as exc:  # el XML no debe tumbar la ingesta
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
