"""CSV de ida y vuelta.

El CSV existe para intercambio y revisión manual (contrato 7.2): se abre en una
hoja de cálculo, se corrige una fila y se vuelve a cargar. La clave es el slug,
igual que en SQL, XML y binario, así que el recorrido se sigue de extremo a
extremo.
"""

from __future__ import annotations

import csv
from datetime import date
from io import StringIO
from typing import Any

from app.core.logging import obtener_logger
from app.core.texto import normalizar_alias, slugify
from app.modelos.dominio import Casa, Personaje, PersonajeAlta, Varita
from app.repos.base import RepositorioPersonajes
from app.servicios.personajes import ServicioPersonajes
from app.servicios.xml_anuario import ServicioXml

LOGGER = obtener_logger("anuario.csv")

CABECERA = [
    "slug",
    "nombre",
    "casa",
    "rol",
    "anioNacimiento",
    "alias",
    "varita_madera",
    "varita_nucleo",
    "varita_longitud_cm",
    "latitud",
    "longitud",
    "nombre_lugar",
    "fecha_nacimiento",
    "lugar_nacimiento",
    "pais_nacimiento",
    "actualizado_en",
]
SEPARADOR_ALIAS = "|"
_CASAS = {casa.value.casefold(): casa for casa in Casa}


def _celda(valor: object) -> str:
    """Valor de celda CSV: los nulos se escriben vacíos, nunca como ``None``."""
    return "" if valor is None else str(valor)


def exportar(personajes: list[Personaje]) -> str:
    """Serializa el catálogo en CSV con cabecera fija y nulos como campo vacío."""
    salida = StringIO()
    escritor = csv.writer(salida, lineterminator="\r\n")
    escritor.writerow(CABECERA)
    for personaje in personajes:
        escritor.writerow(
            [
                personaje.slug,
                personaje.nombre,
                personaje.casa.value,
                _celda(personaje.rol),
                _celda(personaje.anio_nacimiento),
                SEPARADOR_ALIAS.join(personaje.alias),
                _celda(personaje.varita.madera if personaje.varita else None),
                _celda(personaje.varita.nucleo if personaje.varita else None),
                _celda(personaje.varita.longitud_cm if personaje.varita else None),
                _celda(personaje.ubicacion_muggle.latitud if personaje.ubicacion_muggle else None),
                _celda(personaje.ubicacion_muggle.longitud if personaje.ubicacion_muggle else None),
                _celda(personaje.ubicacion_muggle.nombre_lugar if personaje.ubicacion_muggle else None),
                _celda(personaje.fecha_nacimiento.isoformat() if personaje.fecha_nacimiento else None),
                _celda(personaje.lugar_nacimiento),
                _celda(personaje.pais_nacimiento),
                personaje.actualizado_en.isoformat(),
            ]
        )
    return salida.getvalue()


def _fecha(texto: str) -> date | None:
    """Fecha ISO del CSV; una fecha mal escrita se descarta en esa celda."""
    if not texto:
        return None
    try:
        return date.fromisoformat(texto)
    except ValueError:
        return None


def _fila_a_alta(fila: dict[str, str]) -> PersonajeAlta:
    """Convierte una fila revisada del CSV en el cuerpo de alta."""
    latitud = (fila.get("latitud") or "").strip()
    longitud = (fila.get("longitud") or "").strip()
    nombre_lugar = (fila.get("nombre_lugar") or "").strip()
    ubicacion = None
    if latitud and longitud and nombre_lugar:
        from app.modelos.dominio import UbicacionMuggle

        ubicacion = UbicacionMuggle(
            latitud=float(latitud), longitud=float(longitud), nombre_lugar=nombre_lugar
        )
    longitud_cm = (fila.get("varita_longitud_cm") or "").strip()
    varita = Varita(
        madera=(fila.get("varita_madera") or "").strip() or None,
        nucleo=(fila.get("varita_nucleo") or "").strip() or None,
        longitud_cm=float(longitud_cm) if longitud_cm else None,
    )
    casa = _CASAS.get((fila.get("casa") or "").strip().casefold(), Casa.SIN_CASA)
    # El contrato llama a la columna «anioNacimiento»; se admite también el
    # nombre en snake_case que usaban exportaciones anteriores.
    anio_bruto = (fila.get("anioNacimiento") or fila.get("anio_nacimiento") or "").strip()
    return PersonajeAlta(
        nombre=(fila.get("nombre") or "").strip(),
        slug=(fila.get("slug") or "").strip() or None,
        casa=casa,
        rol=(fila.get("rol") or "").strip() or None,
        anio_nacimiento=int(anio_bruto) if anio_bruto else None,
        alias=[
            parte
            for parte in (fila.get("alias") or "").split(SEPARADOR_ALIAS)
            if parte.strip()
        ],
        varita=varita if varita.util() else None,
        ubicacion_muggle=ubicacion,
        fecha_nacimiento=_fecha((fila.get("fecha_nacimiento") or "").strip()),
        lugar_nacimiento=(fila.get("lugar_nacimiento") or "").strip() or None,
        pais_nacimiento=(fila.get("pais_nacimiento") or "").strip() or None,
    )


class ServicioCsv:
    """Exportación filtrada e importación de correcciones."""

    def __init__(
        self,
        repositorio: RepositorioPersonajes,
        personajes: ServicioPersonajes,
        xml: ServicioXml,
    ) -> None:
        """Recibe sus dependencias ya construidas (las crea ``app.contenedor``)."""
        self._repositorio = repositorio
        self._personajes = personajes
        self._xml = xml

    def exportar(
        self,
        q: str | None = None,
        casa: Casa | None = None,
        rol: str | None = None,
        orden: str = "nombre",
    ) -> str:
        """Genera el CSV de las fichas que cumplen los filtros y lo registra en el log."""
        seleccion = self._personajes.todos_con_filtro(q=q, casa=casa, rol=rol, orden=orden)
        LOGGER.info("csv_exportado", registros=len(seleccion))
        return exportar(seleccion)

    def importar(self, contenido: str) -> dict[str, Any]:
        """Aplica las filas revisadas: actualiza por slug o crea si no existe."""
        lector = csv.DictReader(StringIO(contenido.lstrip("\ufeff")))
        creados = actualizados = descartados = 0
        motivos: list[str] = []
        for numero, fila in enumerate(lector, start=2):
            try:
                alta = _fila_a_alta(fila)
            except ValueError as exc:
                descartados += 1
                motivos.append(f"línea {numero}: {exc}")
                continue
            if not alta.nombre:
                descartados += 1
                motivos.append(f"línea {numero}: sin nombre")
                continue
            slug = slugify(alta.slug or alta.nombre)
            existente = self._repositorio.obtener_por_slug(slug)
            if existente is None:
                self._personajes.crear(alta.model_copy(update={"slug": slug}))
                creados += 1
                continue
            cambios: dict[str, object] = {
                "nombre": alta.nombre,
                "casa": alta.casa,
                "rol": alta.rol,
                "anio_nacimiento": alta.anio_nacimiento,
                "alias": normalizar_alias(alta.alias),
                "varita": alta.varita,
                "fecha_nacimiento": alta.fecha_nacimiento,
                "lugar_nacimiento": alta.lugar_nacimiento,
                "pais_nacimiento": alta.pais_nacimiento,
            }
            if alta.ubicacion_muggle is not None:
                cambios["ubicacion_muggle"] = alta.ubicacion_muggle
            actualizado = self._repositorio.actualizar(existente.id, cambios)
            if actualizado is not None:
                self._xml.sincronizar(actualizado)
            actualizados += 1
        resultado = {
            "procesados": creados + actualizados + descartados,
            "creados": creados,
            "actualizados": actualizados,
            "descartados": descartados,
            "motivos": motivos,
        }
        LOGGER.info("csv_importado", **resultado)
        return resultado
