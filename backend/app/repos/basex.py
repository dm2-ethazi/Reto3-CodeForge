"""Base XML nativa.

Dos implementaciones de la misma interfaz:

* :class:`BaseXRest` habla con BaseX 12 por su interfaz REST (``/rest``): crea el
  documento al dar de alta la ficha, fusiona la identidad que manda PostgreSQL y
  deja que el bloque editorial solo cambie por el PUT de la API.
* :class:`XmlMemoria` mantiene los documentos en memoria para el CI, donde no hay
  BaseX arrancado. La consulta XQuery libre no se simula: devuelve 503, porque
  fingirla daría una falsa sensación de cumplimiento del pliego.
"""

from __future__ import annotations

from threading import RLock
from typing import Any
from xml.sax.saxutils import escape

import httpx
from lxml import etree

from app.core.config import Ajustes
from app.core.errors import ApiError
from app.core.logging import obtener_logger

LOGGER = obtener_logger("anuario.basex")
NS = "https://anuario.hogwarts/schema/v1"


def _es_documento(texto: str) -> bool:
    """BaseX responde con el listado de la base si la ruta no existe.

    ``GET /rest/base/personajes/x.xml`` devuelve 200 y ``<database .../>`` cuando
    el documento no está; confundirlo con una ficha impediría crearla nunca.
    """
    return not texto.lstrip().startswith("<database")


def _literal(valor: str) -> str:
    """Escapa un literal XQuery entrecomillado (nunca se interpola sin escapar)."""
    return "'" + valor.replace("&", "&amp;").replace("'", "''") + "'"


class BaseXRest:
    """Cliente de la base XML nativa por HTTP."""

    nombre = "basex"

    def __init__(self, ajustes: Ajustes, cliente: httpx.Client | None = None) -> None:
        """Prepara el cliente HTTP (10 s de timeout) contra la API REST de BaseX con
        usuario y clave.
        """
        self._base = ajustes.basex_url.rstrip("/")
        self._coleccion = ajustes.basex_coleccion
        self._auth = (ajustes.basex_usuario, ajustes.basex_clave)
        self._cliente = cliente or httpx.Client(timeout=10.0)
        self._coleccion_lista = False

    # --- Infraestructura ---------------------------------------------------
    def _ruta(self, sufijo: str = "") -> str:
        """URL absoluta de la API REST de BaseX con el sufijo dado."""
        return f"{self._base}/rest{sufijo}"

    def _peticion(self, metodo: str, sufijo: str = "", **kwargs: Any) -> httpx.Response:
        """Hace la petición a BaseX; si la red falla, registra el error y lanza
        ``BASE_XML_NO_DISPONIBLE`` (503).
        """
        try:
            return self._cliente.request(metodo, self._ruta(sufijo), auth=self._auth, **kwargs)
        except httpx.HTTPError as exc:
            LOGGER.error("basex_no_disponible", detalle=type(exc).__name__)
            raise ApiError(
                "BASE_XML_NO_DISPONIBLE",
                "La base XML nativa no responde.",
                503,
            ) from exc

    def disponible(self) -> bool:
        """Indica si BaseX responde 200 en la raíz REST."""
        try:
            return self._peticion("GET").status_code == 200
        except ApiError:
            return False

    # --- Operaciones del contrato -----------------------------------------
    def _asegurar_coleccion(self) -> None:
        """BaseX no crea la base al guardar un documento: hay que crearla antes."""
        if self._coleccion_lista:
            return
        respuesta = self._peticion("GET", f"/{self._coleccion}")
        if respuesta.status_code == 404:
            creada = self._peticion("PUT", f"/{self._coleccion}")
            if creada.status_code >= 400:
                raise ApiError(
                    "BASE_XML_NO_DISPONIBLE",
                    f"No se pudo crear la colección XML «{self._coleccion}».",
                    503,
                )
            LOGGER.info("basex_coleccion_creada", coleccion=self._coleccion)
        self._coleccion_lista = True

    def _ruta_documento(self, slug: str) -> str:
        """Ruta del documento del personaje dentro de la colección:
        ``personajes/{slug}.xml``.
        """
        return f"/{self._coleccion}/personajes/{slug}.xml"

    def crear_si_falta(self, slug: str, documento: str) -> bool:
        """Crea el documento si aún no existe y dice si lo ha creado."""
        self._asegurar_coleccion()
        existente = self._peticion("GET", self._ruta_documento(slug))
        if existente.status_code == 200 and _es_documento(existente.text):
            return False
        respuesta = self._peticion(
            "PUT",
            self._ruta_documento(slug),
            content=documento.encode("utf-8"),
            headers={"Content-Type": "application/xml; charset=utf-8"},
        )
        if respuesta.status_code >= 400:
            raise ApiError(
                "XML_INVALIDO",
                f"BaseX rechazó el documento de «{slug}» ({respuesta.status_code}).",
                422,
            )
        return True

    def fusionar_identidad(self, slug: str, nombre: str, casa: str, rol: str) -> None:
        """XQuery Update sobre la identidad; el bloque editorial no se toca."""
        xquery = (
            f"let $d := doc('{self._coleccion}/personajes/{slug}.xml') "
            "return ("
            f"replace value of node $d/*:personaje/@casa with {_literal(casa)}, "
            f"replace value of node $d/*:personaje/@rol with {_literal(rol)}, "
            f"replace value of node $d/*:personaje/*:identidad/*:nombre with {_literal(nombre)}"
            ")"
        )
        self._consulta(xquery)

    def guardar_editorial(self, slug: str, fragmento: str) -> None:
        """Sustituye el nodo ``editorial`` por el nuevo, ya validado."""
        xquery = (
            f"let $d := doc('{self._coleccion}/personajes/{slug}.xml') "
            f"let $nuevo := parse-xml({_literal(fragmento)})/* "
            "return replace node $d/*:personaje/*:editorial with $nuevo"
        )
        self._consulta(xquery)

    def obtener(self, slug: str) -> str | None:
        """Lee el documento del personaje; ``None`` si no existe y 503 si BaseX falla."""
        respuesta = self._peticion("GET", self._ruta_documento(slug))
        if respuesta.status_code == 404:
            return None
        if respuesta.status_code >= 400:
            raise ApiError("BASE_XML_NO_DISPONIBLE", "No se pudo leer el documento XML.", 503)
        if not _es_documento(respuesta.text):
            return None
        return respuesta.text

    def listar(self, casa: str | None, consulta: str | None) -> str:
        """XQuery sobre la colección: filtra por casa y por nombre sin acentos y
        devuelve ``<fichas>`` ordenadas.
        """
        self._asegurar_coleccion()
        condiciones = ["true()"]
        if casa:
            condiciones.append(f"$p/*:personaje/@casa = {_literal(casa)}")
        if consulta:
            # Se normalizan los dos lados: el texto del documento y la aguja.
            aguja = _literal(consulta.lower())
            condiciones.append(
                "contains(translate(lower-case($p/*:personaje/*:identidad/*:nombre), "
                "'áéíóúüñ', 'aeiouun'), "
                f"translate({aguja}, 'áéíóúüñ', 'aeiouun'))"
            )
        xquery = (
            "<fichas>{"
            f"for $p in collection('{self._coleccion}/personajes')"
            f" where {' and '.join(condiciones)}"
            " order by $p/*:personaje/*:identidad/*:nombre"
            " return <ficha slug=\"{$p/*:personaje/@slug/string()}\""
            " casa=\"{$p/*:personaje/@casa/string()}\""
            " rol=\"{$p/*:personaje/@rol/string()}\">"
            "{$p/*:personaje/*:identidad/*:nombre/text()}</ficha>"
            "}</fichas>"
        )
        return self._consulta(xquery)

    def consulta(self, xquery: str) -> str:
        """Ejecuta una XQuery libre ya revisada por el servicio (solo lectura)."""
        return self._consulta(xquery)

    def _consulta(self, xquery: str) -> str:
        """Ejecuta la consulta con el XML que espera el REST desde BaseX 7.2.

        El cuerpo crudo ya no se evalúa como XQuery: hay que enviar
        ``<query><text>…</text></query>`` en el espacio de nombres del REST. El
        texto va escapado, así que la consulta no puede inyectar marcado.
        """
        cuerpo = (
            '<query xmlns="http://basex.org/rest"><text>'
            f"{escape(xquery)}"
            "</text></query>"
        )
        respuesta = self._peticion(
            "POST",
            content=cuerpo.encode("utf-8"),
            headers={"Content-Type": "application/xml; charset=utf-8"},
        )
        if respuesta.status_code >= 400:
            raise ApiError(
                "BASE_XML_NO_DISPONIBLE",
                "BaseX no pudo ejecutar la consulta.",
                503,
            )
        return respuesta.text


class XmlMemoria:
    """Doble en memoria de la base XML, con las mismas operaciones."""

    nombre = "memoria"

    def __init__(self) -> None:
        """Documentos XML en un diccionario por slug, protegido con un cerrojo."""
        self._documentos: dict[str, str] = {}
        self._lock = RLock()

    def disponible(self) -> bool:
        """La base en memoria siempre está disponible."""
        return True

    def crear_si_falta(self, slug: str, documento: str) -> bool:
        """Guarda el documento solo si el slug no tiene uno; devuelve si lo ha creado."""
        with self._lock:
            if slug in self._documentos:
                return False
            self._documentos[slug] = documento
            return True

    def fusionar_identidad(self, slug: str, nombre: str, casa: str, rol: str) -> None:
        """Reescribe casa, rol y nombre con lxml; crea ``<identidad>`` si faltaba."""
        with self._lock:
            documento = self._documentos.get(slug)
            if documento is None:
                raise ApiError("NO_ENCONTRADO", f"No existe el documento XML de «{slug}».", 404)
            arbol = etree.fromstring(documento.encode("utf-8"))
            arbol.set("casa", casa)
            arbol.set("rol", rol)
            nodo = arbol.find(f"{{{NS}}}identidad/{{{NS}}}nombre")
            if nodo is None:
                identidad = arbol.find(f"{{{NS}}}identidad")
                if identidad is None:
                    identidad = etree.SubElement(arbol, f"{{{NS}}}identidad")
                nodo = etree.SubElement(identidad, f"{{{NS}}}nombre")
            nodo.text = nombre
            self._documentos[slug] = etree.tostring(arbol, encoding="unicode")

    def guardar_editorial(self, slug: str, fragmento: str) -> None:
        """Sustituye (o añade) el bloque ``<editorial>`` del documento."""
        with self._lock:
            documento = self._documentos.get(slug)
            if documento is None:
                raise ApiError("NO_ENCONTRADO", f"No existe el documento XML de «{slug}».", 404)
            arbol = etree.fromstring(documento.encode("utf-8"))
            nuevo = etree.fromstring(fragmento.encode("utf-8"))
            actual = arbol.find(f"{{{NS}}}editorial")
            if actual is not None:
                arbol.replace(actual, nuevo)
            else:
                arbol.append(nuevo)
            self._documentos[slug] = etree.tostring(arbol, encoding="unicode")

    def obtener(self, slug: str) -> str | None:
        """Documento del personaje, o ``None``."""
        with self._lock:
            return self._documentos.get(slug)

    def listar(self, casa: str | None, consulta: str | None) -> str:
        """Misma salida ``<fichas>`` que BaseX, filtrando en Python por casa y nombre."""
        with self._lock:
            documentos = list(self._documentos.values())
        raiz = etree.Element("fichas")
        for documento in documentos:
            arbol = etree.fromstring(documento.encode("utf-8"))
            valor_casa = arbol.get("casa")
            if casa and valor_casa != casa:
                continue
            nombre = arbol.findtext(f"{{{NS}}}identidad/{{{NS}}}nombre", default="")
            if consulta and consulta.casefold() not in nombre.casefold():
                continue
            ficha = etree.SubElement(raiz, "ficha")
            ficha.set("slug", arbol.get("slug", ""))
            ficha.set("casa", valor_casa or "")
            ficha.set("rol", arbol.get("rol", ""))
            ficha.text = nombre
        return etree.tostring(raiz, encoding="unicode")

    def consulta(self, xquery: str) -> str:
        """Sin BaseX no hay XQuery libre: responde ``BASE_XML_NO_DISPONIBLE`` (503)."""
        raise ApiError(
            "BASE_XML_NO_DISPONIBLE",
            "La consulta XQuery libre necesita BaseX; no hay base nativa configurada.",
            503,
        )
