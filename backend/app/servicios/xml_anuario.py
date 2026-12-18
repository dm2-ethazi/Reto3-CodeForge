"""Documento XML del anuario: ficha editorial, validación y consulta segura.

El XML **no es una copia del personaje** (contrato 4.4): PostgreSQL sigue siendo
el dueño de los hechos y BaseX guarda lo que no encaja en columnas —biografía,
citas, curiosidades y etiquetas— más un espejo de identidad de solo lectura para
poder filtrar con XQuery. Por eso el documento se crea al dar de alta la ficha y
nunca se reconstruye: solo se fusiona su identidad.
"""

from __future__ import annotations

import hashlib
from datetime import UTC, datetime
from pathlib import Path

from lxml import etree

from app.core.errors import ApiError
from app.core.logging import obtener_logger
from app.modelos.dominio import Editorial, EditorialEntrada, Personaje
from app.repos.base import AlmacenXml

LOGGER = obtener_logger("anuario.xml")
NS = "https://anuario.hogwarts/schema/v1"

# Palabras que delatarían una actualización en el endpoint de consulta ad-hoc.
PALABRAS_ACTUALIZACION = (
    "insert",
    "delete",
    "replace",
    "rename",
    "update",
    "copy ",
    "create",
    "drop",
    "transform",
    "db:add",
    "db:put",
)


def _elemento(padre: etree._Element, nombre: str, texto: str | None = None) -> etree._Element:
    """Añade un hijo en el espacio de nombres del anuario, con texto opcional."""
    nodo = etree.SubElement(padre, f"{{{NS}}}{nombre}")
    if texto is not None:
        nodo.text = texto
    return nodo


def _lista(padre: etree._Element, nombre: str, hijo: str, valores: list[str]) -> None:
    """Añade un contenedor con un hijo por cada valor (citas, curiosidades, etiquetas)."""
    contenedor = _elemento(padre, nombre)
    for valor in valores:
        _elemento(contenedor, hijo, valor)


def construir_editorial(editorial: Editorial) -> etree._Element:
    """Bloque ``editorial`` completo, con su sello de revisión si lo hay."""
    nodo = etree.Element(f"{{{NS}}}editorial", nsmap={None: NS})
    _lista(nodo, "biografia", "parrafo", editorial.biografia)
    _lista(nodo, "citas", "cita", editorial.citas)
    _lista(nodo, "curiosidades", "curiosidad", editorial.curiosidades)
    _lista(nodo, "etiquetas", "etiqueta", editorial.etiquetas)
    revision = _elemento(nodo, "revision")
    if editorial.revision_usuario:
        revision.set("usuario", editorial.revision_usuario)
    if editorial.revision_fecha:
        revision.set("fecha", editorial.revision_fecha.isoformat())
    return nodo


def construir_documento(personaje: Personaje, editorial: Editorial | None = None) -> bytes:
    """Documento completo: identidad (espejo) + ficha editorial."""
    raiz = etree.Element(
        f"{{{NS}}}personaje",
        nsmap={None: NS},
        slug=personaje.slug,
        casa=personaje.casa.value,
        rol=personaje.rol or "",
    )
    identidad = _elemento(raiz, "identidad")
    _elemento(identidad, "nombre", personaje.nombre)
    raiz.append(construir_editorial(editorial or Editorial()))
    return etree.tostring(raiz, xml_declaration=True, encoding="utf-8")


def leer_editorial(documento: str) -> Editorial:
    """Extrae la ficha editorial del documento guardado en BaseX."""
    arbol = etree.fromstring(documento.encode("utf-8"))
    nodo = arbol.find(f"{{{NS}}}editorial")
    if nodo is None:
        return Editorial()
    revision = nodo.find(f"{{{NS}}}revision")
    fecha: datetime | None = None
    if revision is not None and revision.get("fecha"):
        try:
            fecha = datetime.fromisoformat(str(revision.get("fecha")))
        except ValueError:  # pragma: no cover - fecha corrupta en un documento ajeno
            fecha = None
    return Editorial(
        biografia=[str(p.text or "") for p in nodo.findall(f"{{{NS}}}biografia/{{{NS}}}parrafo")],
        citas=[str(c.text or "") for c in nodo.findall(f"{{{NS}}}citas/{{{NS}}}cita")],
        curiosidades=[
            str(c.text or "") for c in nodo.findall(f"{{{NS}}}curiosidades/{{{NS}}}curiosidad")
        ],
        etiquetas=[str(e.text or "") for e in nodo.findall(f"{{{NS}}}etiquetas/{{{NS}}}etiqueta")],
        revision_usuario=str(revision.get("usuario")) if revision is not None and revision.get("usuario") else None,
        revision_fecha=fecha,
    )


def etag(documento: str) -> str:
    """ETag débil basado en la huella del documento."""
    return f'"{hashlib.sha256(documento.encode("utf-8")).hexdigest()}"'


def validar_documento(documento: bytes, directorio_xsd: Path) -> None:
    """Valida contra el XSD y responde 422 ``XML_INVALIDO`` si no cumple."""
    esquema_path = directorio_xsd / "anuario.xsd"
    try:
        esquema = etree.XMLSchema(etree.parse(str(esquema_path)))
    except (etree.XMLSchemaParseError, OSError) as exc:  # pragma: no cover - error de instalación
        LOGGER.error("xsd_no_disponible", ruta=str(esquema_path), detalle=str(exc))
        raise ApiError("ERROR_INTERNO", "El esquema XSD no está disponible.", 500) from exc

    try:
        arbol = etree.fromstring(documento)
    except etree.XMLSyntaxError as exc:
        raise ApiError("XML_INVALIDO", "El documento XML no está bien formado.", 422) from exc

    if not esquema.validate(arbol):
        motivos = "; ".join(error.message for error in esquema.error_log[:3])
        raise ApiError("XML_INVALIDO", f"El documento no valida contra el XSD: {motivos}", 422)


class ServicioXml:
    """Orquesta creación, fusión de identidad y edición editorial."""

    def __init__(self, almacen: AlmacenXml, directorio_xsd: Path) -> None:
        """Recibe el almacén XML (BaseX o memoria) y la carpeta del XSD."""
        self._almacen = almacen
        self._directorio_xsd = directorio_xsd

    @property
    def almacen(self) -> AlmacenXml:
        """Almacén XML en uso."""
        return self._almacen

    # --- Sincronización desde PostgreSQL -----------------------------------
    def sincronizar(self, personaje: Personaje, estricto: bool = False) -> None:
        """Crea el documento si falta y fusiona solo la identidad.

        En el alta y la edición el fallo del almacén XML no debe tumbar la
        operación principal (la fuente de verdad es PostgreSQL), pero sí queda
        registrado; en los endpoints de XML se propaga con ``estricto``.
        """
        try:
            editorial = self.leer_editorial(personaje.slug) or Editorial()
            documento = construir_documento(personaje, editorial)
            validar_documento(documento, self._directorio_xsd)
            if not self._almacen.crear_si_falta(personaje.slug, documento.decode("utf-8")):
                self._almacen.fusionar_identidad(
                    personaje.slug, personaje.nombre, personaje.casa.value, personaje.rol or ""
                )
        except ApiError:
            if estricto:
                raise
            LOGGER.warning("xml_no_sincronizado", slug=personaje.slug)

    def reindexar(self, personajes: list[Personaje]) -> dict[str, int | str]:
        """Fusiona la identidad de todo el catálogo; nunca toca la editorial."""
        creados = fusionados = 0
        for personaje in personajes:
            documento = construir_documento(personaje, Editorial())
            validar_documento(documento, self._directorio_xsd)
            if self._almacen.crear_si_falta(personaje.slug, documento.decode("utf-8")):
                creados += 1
            else:
                self._almacen.fusionar_identidad(
                    personaje.slug, personaje.nombre, personaje.casa.value, personaje.rol or ""
                )
                fusionados += 1
        LOGGER.info("xml_reindexado", creados=creados, fusionados=fusionados)
        return {
            "documentos": creados + fusionados,
            "fusionados": fusionados,
            "creados": creados,
            "coleccion": self._almacen.nombre,
        }

    # --- Lectura -----------------------------------------------------------
    def obtener(self, slug: str) -> str:
        """Documento XML del personaje; 404 si no existe."""
        documento = self._almacen.obtener(slug)
        if documento is None:
            raise ApiError("NO_ENCONTRADO", f"No existe el documento XML de «{slug}».", 404)
        return documento

    def leer_editorial(self, slug: str) -> Editorial | None:
        """Bloque editorial del personaje ya leído, o ``None`` si no tiene documento."""
        documento = self._almacen.obtener(slug)
        if documento is None:
            return None
        return leer_editorial(documento)

    def listar(self, casa: str | None, consulta: str | None) -> str:
        """Fichas XML filtradas por casa y nombre."""
        return self._almacen.listar(casa, consulta)

    # --- Edición editorial -------------------------------------------------
    def actualizar_editorial(
        self,
        personaje: Personaje,
        entrada: EditorialEntrada,
        usuario: str,
        if_match: str | None = None,
    ) -> tuple[str, str]:
        """Escribe la ficha editorial con XQuery Update y devuelve XML y ETag."""
        actual = self.obtener(personaje.slug)
        if if_match and _normalizar_etag(if_match) != _normalizar_etag(etag(actual)):
            raise ApiError(
                "CONFLICTO_EDICION",
                "El documento cambió desde que lo leíste; vuelve a cargarlo antes de guardar.",
                409,
            )
        editorial = Editorial(
            biografia=entrada.biografia,
            citas=entrada.citas,
            curiosidades=entrada.curiosidades,
            etiquetas=entrada.etiquetas,
            revision_usuario=usuario,
            revision_fecha=datetime.now(UTC),
        )
        documento = construir_documento(personaje, editorial)
        validar_documento(documento, self._directorio_xsd)
        fragmento = etree.tostring(construir_editorial(editorial), encoding="unicode")
        self._almacen.guardar_editorial(personaje.slug, fragmento)
        guardado = self.obtener(personaje.slug)
        return guardado, etag(guardado)

    def validar(self, documento: str) -> None:
        """Valida un XML recibido sin guardarlo (``POST /xml/validar``)."""
        validar_documento(documento.encode("utf-8"), self._directorio_xsd)

    def consulta_libre(self, xquery: str) -> str:
        """Consulta ad-hoc de solo lectura con lista negra de actualizaciones."""
        expresion = xquery.strip()
        if not expresion or len(expresion) > 4000:
            raise ApiError("VALIDACION", "La consulta debe tener entre 1 y 4000 caracteres.", 422)
        minusculas = expresion.casefold()
        if any(palabra in minusculas for palabra in PALABRAS_ACTUALIZACION):
            raise ApiError(
                "VALIDACION",
                "Solo se permiten consultas de lectura; las actualizaciones van por PUT.",
                422,
            )
        return self._almacen.consulta(expresion)


def _normalizar_etag(valor: str) -> str:
    """Quita ``W/`` y comillas para comparar el ``If-Match`` con el ``ETag``."""
    return valor.strip().removeprefix("W/").strip('"')
