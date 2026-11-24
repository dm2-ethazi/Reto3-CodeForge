"""Documento XML del anuario: generación, validación y consulta segura.

El flujo es siempre el mismo: se construye el documento a partir del modelo
canónico, se valida contra ``xsd/anuario.xsd`` y solo entonces se entrega al
almacén. Un XML inválido no llega a BaseX (contrato 8.3).
"""

from __future__ import annotations

from pathlib import Path

from lxml import etree

from app.core.errors import ApiError
from app.core.logging import obtener_logger
from app.modelos.dominio import Personaje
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


def construir_documento(personaje: Personaje) -> bytes:
    """Serializa el personaje con la estructura que exige el XSD."""
    raiz = etree.Element(f"{{{NS}}}personaje", nsmap={None: NS}, slug=personaje.slug)
    etree.SubElement(raiz, f"{{{NS}}}nombre").text = personaje.nombre
    etree.SubElement(raiz, f"{{{NS}}}casa").text = personaje.casa.value
    if personaje.rol:
        etree.SubElement(raiz, f"{{{NS}}}rol").text = personaje.rol
    if personaje.alias:
        contenedor = etree.SubElement(raiz, f"{{{NS}}}alias")
        for alias in personaje.alias:
            etree.SubElement(contenedor, f"{{{NS}}}alias").text = alias
    if personaje.varita and personaje.varita.util():
        varita = etree.SubElement(raiz, f"{{{NS}}}varita")
        if personaje.varita.madera:
            varita.set("madera", personaje.varita.madera)
        if personaje.varita.nucleo:
            varita.set("nucleo", personaje.varita.nucleo)
        if personaje.varita.longitud_cm is not None:
            varita.set("longitud_cm", f"{personaje.varita.longitud_cm:.1f}")
    if personaje.ubicacion_muggle:
        ubicacion = etree.SubElement(raiz, f"{{{NS}}}ubicacion_muggle")
        ubicacion.set("latitud", f"{personaje.ubicacion_muggle.latitud:.6f}")
        ubicacion.set("longitud", f"{personaje.ubicacion_muggle.longitud:.6f}")
        etree.SubElement(ubicacion, f"{{{NS}}}nombre_lugar").text = (
            personaje.ubicacion_muggle.nombre_lugar
        )
    medios = personaje.medios
    if any((medios.retrato, medios.autorretrato, medios.video)):
        nodo_medios = etree.SubElement(raiz, f"{{{NS}}}medios")
        for atributo in ("retrato", "autorretrato", "video"):
            valor = getattr(medios, atributo)
            if valor:
                nodo_medios.set(atributo, valor)
    if personaje.descripcion:
        etree.SubElement(raiz, f"{{{NS}}}descripcion").text = personaje.descripcion
    return etree.tostring(raiz, xml_declaration=True, encoding="utf-8")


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
    """Orquesta generación, validación y almacenamiento de los documentos."""

    def __init__(self, almacen: AlmacenXml, directorio_xsd: Path) -> None:
        self._almacen = almacen
        self._directorio_xsd = directorio_xsd

    @property
    def almacen(self) -> AlmacenXml:
        return self._almacen

    def sincronizar(self, personaje: Personaje, estricto: bool = False) -> None:
        """Guarda el documento del personaje validado contra el XSD.

        En el alta y la edición el fallo del almacén XML no debe tumbar la
        operación principal (la fuente de verdad es PostgreSQL), pero sí queda
        registrado; en los endpoints de XML se propaga con ``estricto``.
        """
        documento = construir_documento(personaje)
        validar_documento(documento, self._directorio_xsd)
        try:
            self._almacen.guardar(personaje.slug, documento.decode("utf-8"))
        except ApiError:
            if estricto:
                raise
            LOGGER.warning("xml_no_sincronizado", slug=personaje.slug)

    def obtener(self, slug: str) -> str:
        documento = self._almacen.obtener(slug)
        if documento is None:
            raise ApiError("NO_ENCONTRADO", f"No existe el documento XML de «{slug}».", 404)
        return documento

    def listar(self, casa: str | None, consulta: str | None) -> str:
        return self._almacen.listar(casa, consulta)

    def modificar_rol(self, slug: str, rol: str) -> str:
        """Modificación persistente en la base nativa y validación del resultado."""
        actualizado = self._almacen.modificar_rol(slug, rol)
        validar_documento(actualizado.encode("utf-8"), self._directorio_xsd)
        return actualizado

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
