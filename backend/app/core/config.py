"""Configuración de la API.

Todo se lee de variables de entorno con el prefijo ``ANUARIO_`` (o de un ``.env``
local que nunca se versiona). No hay configuración oculta: cada valor tiene un
nombre documentado en ``.env.example`` y en el manual de instalación.
"""

from __future__ import annotations

from functools import cached_property
from pathlib import Path

from pydantic import Field
from pydantic_settings import BaseSettings, SettingsConfigDict


class Ajustes(BaseSettings):
    """Ajustes de ejecución. Los valores por defecto permiten arrancar sin nada."""

    model_config = SettingsConfigDict(
        env_prefix="ANUARIO_",
        env_file=".env",
        env_file_encoding="utf-8",
        extra="ignore",
    )

    # --- Identidad del servicio -------------------------------------------
    entorno: str = "dev"
    version: str = "0.1.0"

    # --- Seguridad ---------------------------------------------------------
    jwt_secreto: str = "secreto-de-desarrollo-cambiar-en-produccion"
    jwt_minutos: int = 30
    admin_correo: str = "admin@anuario.test"
    admin_clave: str = "Admin12345"
    auror_correo: str = "auror@anuario.test"
    auror_clave: str = "Auror12345"

    # --- Persistencia ------------------------------------------------------
    # Vacío = repositorio en memoria, pensado para tests y para el job del CI,
    # que no levanta servicios. En despliegue se usa PostgreSQL.
    database_url: str = ""
    basex_url: str = ""
    basex_usuario: str = "admin"
    basex_clave: str = "admin"
    basex_coleccion: str = "anuario"
    # En Compose, BaseX arranca a la vez que la API: se le da margen al enlazar.
    basex_espera_s: int = 40

    # --- Ficheros ----------------------------------------------------------
    datos_dir: Path = Path("datos")
    directorio_xsd: Path = Field(default_factory=lambda: Path(__file__).resolve().parents[2] / "xsd")

    # Límites del contrato (apartado 10.2)
    imagen_max_bytes: int = 5 * 1024 * 1024
    video_max_bytes: int = 80 * 1024 * 1024
    video_max_segundos: int = 60
    imagen_lado_max: int = 1080
    miniatura_lado: int = 320

    # --- Ingesta PotterDB --------------------------------------------------
    potterdb_url: str = "https://api.potterdb.com/v1"
    potterdb_tamano_pagina: int = 50
    potterdb_max_paginas: int = 0  # 0 = recorrer todo el catálogo
    potterdb_pausa_s: float = 1.0  # ritmo máximo de una petición por segundo
    potterdb_reintentos: int = 3
    # El retrato llega como enlace: se descarga y se guarda con nuestro formato.
    potterdb_imagenes: bool = True
    potterdb_imagen_timeout_s: float = 20.0

    # Repositorio en memoria: carga seis personajes de ejemplo al arrancar.
    sembrar_demo: bool = True

    # --- HTTP --------------------------------------------------------------
    cors_origenes: list[str] = [
        "http://localhost",
        "http://127.0.0.1",
        "http://localhost:8080",
        "http://127.0.0.1:8080",
    ]
    logs_nivel: str = "INFO"

    @cached_property
    def medios_dir(self) -> Path:
        """Los binarios viven en ``datos/medios`` (volumen del servidor)."""
        return self.datos_dir / "medios"

    @cached_property
    def instantaneas_dir(self) -> Path:
        """Carpeta de las instantáneas JSON que deja cada importación de PotterDB."""
        return self.datos_dir / "instantaneas"

    @cached_property
    def exportaciones_dir(self) -> Path:
        """Carpeta de los CSV exportados y del sobre binario ``anuario.anu``."""
        return self.datos_dir / "exportaciones"

    @cached_property
    def logs_fichero(self) -> Path:
        """Fichero de log JSON que rota cada noche; vive en el volumen de datos."""
        return self.datos_dir / "logs" / "backend.log"

    @property
    def usa_postgres(self) -> bool:
        """Indica si hay URL de PostgreSQL; sin ella se usa el repositorio en memoria."""
        return bool(self.database_url.strip())

    @property
    def usa_basex(self) -> bool:
        """Indica si hay URL de BaseX; sin ella el XML se guarda en memoria."""
        return bool(self.basex_url.strip())
