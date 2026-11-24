"""Estado del servicio y arranque sin servicios externos."""

from __future__ import annotations

from pathlib import Path

from app.core.config import Ajustes
from app.main import crear_aplicacion
from fastapi.testclient import TestClient


def test_salud_informa_de_las_dependencias(cliente: TestClient) -> None:
    respuesta = cliente.get("/health")

    assert respuesta.status_code == 200
    cuerpo = respuesta.json()
    assert cuerpo["estado"] == "ok"
    assert cuerpo["dependencias"]["persistencia"] == "memoria"
    assert cuerpo["dependencias"]["xml"] == "memoria"
    assert "version" in cuerpo


def test_el_catalogo_es_publico(cliente: TestClient) -> None:
    respuesta = cliente.get("/api/v1/personajes")

    assert respuesta.status_code == 200
    assert respuesta.json()["total"] == 0


def test_la_documentacion_openapi_esta_expuesta(cliente: TestClient) -> None:
    esquema = cliente.get("/openapi.json").json()

    assert esquema["info"]["title"] == "Anuario Digital de Hogwarts"
    assert "/api/v1/personajes" in esquema["paths"]


def test_los_datos_de_demo_se_siembran_sin_postgres(ajustes: Ajustes, tmp_path: Path) -> None:
    config = ajustes.model_copy(update={"sembrar_demo": True, "datos_dir": tmp_path / "demo"})
    with TestClient(crear_aplicacion(config)) as cliente:
        respuesta = cliente.get("/api/v1/personajes")

    assert respuesta.status_code == 200
    assert respuesta.json()["total"] == 6
