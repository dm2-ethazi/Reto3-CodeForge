"""Errores normalizados, traza y enmascarado de credenciales."""

from __future__ import annotations

from app.core.logging import MASCARA, enmascarar
from fastapi.testclient import TestClient


def test_ruta_inexistente_devuelve_el_cuerpo_del_contrato(cliente: TestClient) -> None:
    respuesta = cliente.get("/api/v1/no-existe")

    assert respuesta.status_code == 404
    cuerpo = respuesta.json()
    assert cuerpo["codigo"] == "NO_ENCONTRADO"
    assert cuerpo["traza_id"]
    assert respuesta.headers["X-Request-Id"] == cuerpo["traza_id"]


def test_se_respeta_la_traza_del_cliente(cliente: TestClient) -> None:
    respuesta = cliente.get("/health", headers={"X-Request-Id": "traza-de-prueba"})

    assert respuesta.headers["X-Request-Id"] == "traza-de-prueba"


def test_metodo_no_permitido(cliente: TestClient) -> None:
    respuesta = cliente.put("/api/v1/personajes")

    assert respuesta.status_code == 405
    assert respuesta.json()["codigo"] == "METODO_NO_PERMITIDO"


def test_error_de_validacion_incluye_detalles(cliente: TestClient) -> None:
    respuesta = cliente.get("/api/v1/personajes", params={"tamano": 0})

    assert respuesta.status_code == 422
    cuerpo = respuesta.json()
    assert cuerpo["codigo"] == "VALIDACION"
    assert cuerpo["detalles"]


def test_error_inesperado_no_filtra_la_traza_tecnica(app, monkeypatch) -> None:
    contenedor = app.state.contenedor

    def explotar(**_: object) -> None:
        raise RuntimeError("fallo interno de prueba")

    monkeypatch.setattr(contenedor.servicio_personajes, "listar", explotar)
    cliente = TestClient(app, raise_server_exceptions=False)

    respuesta = cliente.get("/api/v1/personajes")

    assert respuesta.status_code == 500
    cuerpo = respuesta.json()
    assert cuerpo["codigo"] == "ERROR_INTERNO"
    assert "fallo interno de prueba" not in cuerpo["mensaje"]
    assert respuesta.headers["X-Request-Id"] == cuerpo["traza_id"]


def test_las_cabeceras_sensibles_se_enmascaran() -> None:
    limpio = enmascarar(
        {
            "Authorization": "Bearer secreto",
            "authorization": "Bearer otro",
            "metodo": "POST",
            "token": "abc",
        }
    )

    assert limpio["Authorization"] == MASCARA
    assert limpio["authorization"] == MASCARA
    assert limpio["token"] == MASCARA
    assert limpio["metodo"] == "POST"
