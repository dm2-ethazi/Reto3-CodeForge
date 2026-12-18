"""Volcado de mantenimiento del catálogo de PotterDB.

El contrato descarta el volcado masivo como operación de la API (4.2): esto es
una herramienta de línea de órdenes para preparar una demo o una máquina nueva.
Uso::

    python -m app.volcado            # todo el catálogo
    python -m app.volcado 5          # solo las cinco primeras páginas
"""

from __future__ import annotations

import sys

from app.core.config import Ajustes
from app.core.logging import configurar_logs, obtener_logger
from app.repos.basex import BaseXRest, XmlMemoria
from app.repos.postgres import PersonajesPostgres
from app.servicios.importacion import ClientePotterDB
from app.servicios.xml_anuario import ServicioXml

LOGGER = obtener_logger("anuario.volcado")


def main(paginas: int = 0) -> int:
    """Vuelca PotterDB en PostgreSQL desde la línea de comandos; devuelve el código de
    salida del proceso.
    """
    ajustes = Ajustes()
    configurar_logs(ajustes.logs_nivel)
    if not ajustes.usa_postgres:
        LOGGER.error("volcado_sin_postgres", detalle="ANUARIO_DATABASE_URL está vacío")
        return 2
    if paginas:
        ajustes.potterdb_max_paginas = paginas

    repositorio = PersonajesPostgres(ajustes)
    almacen = BaseXRest(ajustes) if ajustes.usa_basex else XmlMemoria()
    servicio_xml = ServicioXml(almacen, ajustes.directorio_xsd)
    cliente = ClientePotterDB(ajustes)

    from app.servicios.normalizador import normalizar

    total = descartados = 0
    for numero, items in cliente.paginas():
        for item in items:
            normalizado = normalizar(item)
            personaje = normalizado.personaje
            if personaje is None:
                descartados += 1
                LOGGER.warning("registro_descartado", pagina=numero, motivo=normalizado.motivo)
                continue
            repositorio.upsert_importado(personaje)
            servicio_xml.sincronizar(personaje)
            total += 1
        LOGGER.info("volcado_pagina", pagina=numero, registros=total)
    LOGGER.info("volcado_finalizado", registros=total, descartados=descartados)
    return 0


if __name__ == "__main__":  # pragma: no cover - herramienta de consola
    sys.exit(main(int(sys.argv[1]) if len(sys.argv) > 1 else 0))
