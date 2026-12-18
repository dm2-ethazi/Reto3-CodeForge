"""Recuento por casa para el panel y los filtros de los clientes."""

from __future__ import annotations

from app.modelos.dominio import Casa
from app.repos.base import RepositorioPersonajes


def resumen_casas(repositorio: RepositorioPersonajes) -> list[dict[str, object]]:
    """Devuelve las cinco casas siempre, con cero cuando no hay nadie."""
    recuento = repositorio.contar_por_casa()
    return [
        {"casa": casa.value, "total": recuento.get(casa.value, 0)}
        for casa in Casa
    ]
