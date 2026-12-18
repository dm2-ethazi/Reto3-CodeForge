"""Datos agregados para el informe del anuario.

El cliente de escritorio pinta el PDF con JasperReports; la API solo entrega los
datos ya agregados para no duplicar reglas en el cliente.
"""

from __future__ import annotations

from collections import Counter
from datetime import UTC, datetime

from app.repos.base import RepositorioPersonajes
from app.servicios.casas import resumen_casas


def generar_informe(repositorio: RepositorioPersonajes) -> dict[str, object]:
    """Totales del anuario por casa y rol, y cuántas fichas tienen retrato, vídeo,
    ubicación y varita.
    """
    personajes = repositorio.todas()
    roles = Counter(p.rol for p in personajes if p.rol)
    return {
        "generadoEn": datetime.now(UTC).isoformat(),
        "total": len(personajes),
        "porCasa": resumen_casas(repositorio),
        "porRol": [{"rol": rol, "total": total} for rol, total in roles.most_common()],
        "conRetrato": sum(1 for p in personajes if p.medios.retrato),
        "conAutorretrato": sum(1 for p in personajes if p.medios.autorretrato),
        "conVideo": sum(1 for p in personajes if p.medios.video),
        "conUbicacionMuggle": sum(1 for p in personajes if p.ubicacion_muggle is not None),
        "conVarita": sum(1 for p in personajes if p.varita is not None),
    }
