"""Fixtures comunes de la suite.

Todo se ejecuta con repositorio en memoria y almacén XML en memoria: el CI no
levanta PostgreSQL ni BaseX. Las pruebas de vídeo usan ``ffmpeg`` si existe.
"""

from __future__ import annotations

import shutil
import subprocess
from collections.abc import Callable, Iterator
from io import BytesIO
from pathlib import Path

import pytest
from app.core.config import Ajustes
from app.core.security import hash_clave
from app.main import crear_aplicacion
from app.modelos.dominio import Rol, Usuario
from fastapi.testclient import TestClient
from PIL import Image

RAIZ = Path(__file__).resolve().parents[1]
ADMIN = ("admin@test.local", "Admin12345")
AUROR = ("auror@test.local", "Auror12345")
VISITANTE = ("visitante@test.local", "Visitante12345")


@pytest.fixture()
def ajustes(tmp_path: Path) -> Ajustes:
    """Ajustes aislados: datos en un directorio temporal y sin servicios externos."""
    return Ajustes(
        entorno="test",
        jwt_secreto="secreto-de-pruebas-suficientemente-largo",
        database_url="",
        basex_url="",
        datos_dir=tmp_path / "datos",
        directorio_xsd=RAIZ / "xsd",
        sembrar_demo=False,
        potterdb_pausa_s=0,
        potterdb_max_paginas=2,
        admin_correo=ADMIN[0],
        admin_clave=ADMIN[1],
        auror_correo=AUROR[0],
        auror_clave=AUROR[1],
    )


@pytest.fixture()
def cliente(ajustes: Ajustes) -> Iterator[TestClient]:
    """Cliente con el ciclo de vida arrancado (siembra de usuarios incluida)."""
    aplicacion = crear_aplicacion(ajustes)
    with TestClient(aplicacion) as test_cliente:
        contenedor = aplicacion.state.contenedor
        if contenedor.usuarios.obtener_por_correo(VISITANTE[0]) is None:
            contenedor.usuarios.crear(
                Usuario(
                    correo=VISITANTE[0],
                    rol=Rol.VISITANTE,
                    hash_clave=hash_clave(VISITANTE[1]),
                )
            )
        yield test_cliente


@pytest.fixture()
def app(cliente: TestClient):
    return cliente.app


def _token(cliente: TestClient, credenciales: tuple[str, str]) -> str:
    respuesta = cliente.post(
        "/api/v1/auth/token",
        json={"correo": credenciales[0], "clave": credenciales[1]},
    )
    assert respuesta.status_code == 200, respuesta.text
    return str(respuesta.json()["access_token"])


@pytest.fixture()
def cabeceras_admin(cliente: TestClient) -> dict[str, str]:
    return {"Authorization": f"Bearer {_token(cliente, ADMIN)}"}


@pytest.fixture()
def cabeceras_auror(cliente: TestClient) -> dict[str, str]:
    return {"Authorization": f"Bearer {_token(cliente, AUROR)}"}


@pytest.fixture()
def cabeceras_visitante(cliente: TestClient) -> dict[str, str]:
    return {"Authorization": f"Bearer {_token(cliente, VISITANTE)}"}


@pytest.fixture()
def crear_personaje(cliente: TestClient, cabeceras_admin: dict[str, str]) -> Callable[..., dict]:
    """Crea un personaje como administrador y devuelve la ficha."""

    def _crear(nombre: str = "Albus Dumbledore", **extra: object) -> dict:
        cuerpo = {"nombre": nombre, **extra}
        respuesta = cliente.post("/api/v1/characters", json=cuerpo, headers=cabeceras_admin)
        assert respuesta.status_code == 201, respuesta.text
        return dict(respuesta.json())

    return _crear


@pytest.fixture()
def png() -> bytes:
    """PNG cuadrado de 200 px, suficiente para probar reescalado y miniatura."""
    buffer = BytesIO()
    Image.new("RGB", (200, 200), (120, 30, 30)).save(buffer, format="PNG")
    return buffer.getvalue()


@pytest.fixture()
def video_mp4(tmp_path: Path) -> Callable[[int], bytes]:
    """Genera un MP4 real de la duración pedida con ffmpeg."""

    def _crear(segundos: int = 2) -> bytes:
        if shutil.which("ffmpeg") is None:
            pytest.skip("ffmpeg no está instalado en este equipo")
        destino = tmp_path / f"video-{segundos}.mp4"
        if not destino.exists():
            subprocess.run(  # noqa: S603 - comando fijo, sin entrada del usuario
                [
                    "ffmpeg",
                    "-y",
                    "-f",
                    "lavfi",
                    "-i",
                    "color=c=black:s=160x120:r=10",
                    "-t",
                    str(segundos),
                    "-c:v",
                    "libx264",
                    "-preset",
                    "ultrafast",
                    "-pix_fmt",
                    "yuv420p",
                    str(destino),
                ],
                capture_output=True,
                check=True,
                timeout=120,
            )
        return destino.read_bytes()

    return _crear
