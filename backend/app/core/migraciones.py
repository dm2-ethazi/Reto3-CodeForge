"""Migraciones idempotentes de PostgreSQL.

El ``initdb`` de Compose solo ejecuta ``sql/*.sql`` cuando el volumen está vacío.
Para que un volumen ya creado reciba las columnas nuevas sin borrar datos, la API
aplica al arrancar los ficheros de ``sql/migraciones`` que aún no estén en
``schema_version`` (contrato 13.3).
"""

from __future__ import annotations

from pathlib import Path

import psycopg

from app.core.config import Ajustes
from app.core.logging import obtener_logger

LOGGER = obtener_logger("anuario.migraciones")

DIRECTORIO = Path(__file__).resolve().parents[2] / "sql" / "migraciones"


def aplicar(ajustes: Ajustes) -> None:
    """Aplica las migraciones pendientes; sin PostgreSQL no hace nada."""
    if not ajustes.usa_postgres or not DIRECTORIO.is_dir():
        return
    ficheros = sorted(DIRECTORIO.glob("*.sql"))
    if not ficheros:
        return
    with psycopg.connect(ajustes.database_url) as conexion:
        conexion.execute(
            """
            CREATE TABLE IF NOT EXISTS schema_version (
                version     TEXT PRIMARY KEY,
                aplicada_en TIMESTAMPTZ NOT NULL DEFAULT now()
            )
            """
        )
        aplicadas = {
            fila[0]
            for fila in conexion.execute("SELECT version FROM schema_version").fetchall()
        }
        for fichero in ficheros:
            version = fichero.stem
            if version in aplicadas:
                continue
            conexion.execute(fichero.read_text(encoding="utf-8"))
            conexion.execute(
                "INSERT INTO schema_version (version) VALUES (%s) ON CONFLICT DO NOTHING",
                (version,),
            )
            LOGGER.info("migracion_aplicada", version=version)
