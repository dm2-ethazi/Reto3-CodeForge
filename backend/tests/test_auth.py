"""Login por JWT y control de acceso por rol."""

from __future__ import annotations

from fastapi.testclient import TestClient

from tests.conftest import ADMIN, AUROR


def test_login_devuelve_token_y_rol(cliente: TestClient) -> None:
    respuesta = cliente.post(
        "/api/v1/auth/token", json={"correo": ADMIN[0], "clave": ADMIN[1]}
    )

    assert respuesta.status_code == 200
    cuerpo = respuesta.json()
    assert cuerpo["token_type"] == "bearer"
    assert cuerpo["rol"] == "ADMIN"
    assert cuerpo["expires_in"] == 1800
    assert cuerpo["access_token"]


def test_login_con_clave_incorrecta_no_revela_si_el_usuario_existe(cliente: TestClient) -> None:
    respuesta = cliente.post(
        "/api/v1/auth/token", json={"correo": ADMIN[0], "clave": "clave-erronea"}
    )

    assert respuesta.status_code == 401
    assert respuesta.json()["codigo"] == "NO_AUTENTICADO"
    assert respuesta.json()["mensaje"] == "Credenciales incorrectas."


def test_perfil_del_token(cliente: TestClient, cabeceras_auror: dict[str, str]) -> None:
    respuesta = cliente.get("/api/v1/auth/yo", headers=cabeceras_auror)

    assert respuesta.status_code == 200
    assert respuesta.json()["correo"] == AUROR[0]
    assert respuesta.json()["rol"] == "AUROR"


def test_sin_token_no_hay_perfil(cliente: TestClient) -> None:
    respuesta = cliente.get("/api/v1/auth/yo")

    assert respuesta.status_code == 401
    assert respuesta.json()["codigo"] == "NO_AUTENTICADO"


def test_token_manipulado_se_rechaza(cliente: TestClient) -> None:
    respuesta = cliente.get(
        "/api/v1/auth/yo", headers={"Authorization": "Bearer no-es-un-token"}
    )

    assert respuesta.status_code == 401
    assert respuesta.json()["codigo"] == "NO_AUTENTICADO"


def test_el_visitante_solo_lee(cliente: TestClient, cabeceras_visitante: dict[str, str]) -> None:
    respuesta = cliente.post(
        "/api/v1/characters", json={"nombre": "Luna Lovegood"}, headers=cabeceras_visitante
    )

    assert respuesta.status_code == 403
    assert respuesta.json()["codigo"] == "SIN_PERMISO"


def test_el_auror_puede_crear_pero_no_borrar(
    cliente: TestClient, cabeceras_auror: dict[str, str]
) -> None:
    creado = cliente.post(
        "/api/v1/characters", json={"nombre": "Nymphadora Tonks"}, headers=cabeceras_auror
    )
    assert creado.status_code == 201

    borrado = cliente.delete(
        f"/api/v1/characters/{creado.json()['id']}", headers=cabeceras_auror
    )
    assert borrado.status_code == 403
    assert borrado.json()["codigo"] == "SIN_PERMISO"


def test_el_log_en_fichero_no_guarda_credenciales(cliente: TestClient, ajustes) -> None:
    token = cliente.post("/api/v1/auth/token", json={"correo": ADMIN[0], "clave": ADMIN[1]}).json()["access_token"]
    cliente.get("/api/v1/auth/yo", headers={"Authorization": f"Bearer {token}"})

    log = ajustes.logs_fichero.read_text(encoding="utf-8")
    assert '"evento": "peticion"' in log
    assert ADMIN[1] not in log
    assert token not in log


def test_get_logs_solo_para_admin(
    cliente: TestClient,
    cabeceras_admin: dict[str, str],
    cabeceras_auror: dict[str, str],
    cabeceras_visitante: dict[str, str],
) -> None:
    cliente.get("/api/v1/characters")

    respuesta = cliente.get("/api/v1/logs?limite=5", headers=cabeceras_admin)
    assert respuesta.status_code == 200
    entradas = respuesta.json()
    assert 0 < len(entradas) <= 5
    assert all("evento" in e for e in entradas)
    assert "Bearer" not in respuesta.text

    assert cliente.get("/api/v1/logs", headers=cabeceras_auror).status_code == 403
    assert cliente.get("/api/v1/logs", headers=cabeceras_visitante).status_code == 403
    assert cliente.get("/api/v1/logs").status_code == 401
