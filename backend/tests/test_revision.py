"""Revisión humana de los datos dudosos importados de PotterDB."""

from __future__ import annotations

from typing import Any
from uuid import uuid4

from app.core.errors import ApiError
from fastapi.testclient import TestClient


def registro(**atributos: Any) -> dict[str, Any]:
    base: dict[str, Any] = {
        "slug": "dobby",
        "name": "Dobby",
        "house": None,
        "alias_names": [],
        "wands": [],
        "jobs": [],
        "titles": [],
    }
    base.update(atributos)
    return {"id": str(uuid4()), "type": "character", "attributes": base}


class ClienteFalso:
    """Un PotterDB mínimo: devuelve siempre la ficha preparada."""

    def __init__(self, detalle: dict[str, Any]) -> None:
        self._detalle = detalle

    def detalle(self, slug: str) -> dict[str, Any]:
        return self._detalle

    def buscar(self, texto: str | None, casa: str | None, maximo: int) -> list[dict[str, Any]]:
        return [self._detalle]

    def descargar(self, url: str) -> tuple[bytes, str]:
        raise ApiError("IMPORTACION_ERROR", "Sin imagen en esta prueba.", 502)


def _importar(cliente: TestClient, cabeceras: dict[str, str], **cuerpo: Any):
    return cliente.post("/api/v1/import/potterdb", json=cuerpo, headers=cabeceras)


def _revisiones(cliente: TestClient, cabeceras: dict[str, str], **params: Any) -> list[dict]:
    respuesta = cliente.get("/api/v1/reviews", params=params, headers=cabeceras)
    assert respuesta.status_code == 200, respuesta.text
    return respuesta.json()


def _importar_con_dudas(cliente: TestClient, cabeceras: dict[str, str], app) -> dict[str, Any]:
    ficha = registro(house="Beauxbatons", born="c. 1926")
    app.state.contenedor.servicio_importacion._cliente = ClienteFalso(ficha)
    respuesta = _importar(cliente, cabeceras, slug="dobby")
    assert respuesta.status_code == 200, respuesta.text
    return respuesta.json()


def test_la_importacion_devuelve_los_datos_dudosos(
    cliente: TestClient, cabeceras_admin: dict[str, str], app
) -> None:
    cuerpo = _importar_con_dudas(cliente, cabeceras_admin, app)

    campos = {pendiente["campo"] for pendiente in cuerpo["pendientes"]}
    assert campos == {"casa", "anioNacimiento"}
    assert cuerpo["importados"] == 1


def test_aceptar_con_valor_escrito_actualiza_la_ficha(
    cliente: TestClient, cabeceras_admin: dict[str, str], app
) -> None:
    cuerpo = _importar_con_dudas(cliente, cabeceras_admin, app)
    casa = next(p for p in cuerpo["pendientes"] if p["campo"] == "casa")

    respuesta = cliente.patch(
        f"/api/v1/reviews/{casa['id']}",
        json={"accion": "ACEPTAR", "valor": "Slytherin"},
        headers=cabeceras_admin,
    )

    assert respuesta.status_code == 200, respuesta.text
    assert respuesta.json()["revision"]["estado"] == "ACEPTADO"
    personaje = respuesta.json()["personaje"]
    assert personaje["casa"] == "Slytherin"
    assert respuesta.json()["revision"]["campo"] == "casa"


def test_aceptar_sin_valor_usa_la_propuesta(
    cliente: TestClient, cabeceras_admin: dict[str, str], app
) -> None:
    cuerpo = _importar_con_dudas(cliente, cabeceras_admin, app)
    anio = next(p for p in cuerpo["pendientes"] if p["campo"] == "anioNacimiento")

    respuesta = cliente.patch(
        f"/api/v1/reviews/{anio['id']}",
        json={"accion": "ACEPTAR"},
        headers=cabeceras_admin,
    )

    assert respuesta.status_code == 200, respuesta.text
    assert respuesta.json()["personaje"]["anioNacimiento"] == 1926


def test_un_rango_de_anios_se_rechaza_con_un_mensaje_claro(
    cliente: TestClient, cabeceras_admin: dict[str, str], app
) -> None:
    cuerpo = _importar_con_dudas(cliente, cabeceras_admin, app)
    anio = next(p for p in cuerpo["pendientes"] if p["campo"] == "anioNacimiento")

    respuesta = cliente.patch(
        f"/api/v1/reviews/{anio['id']}",
        json={
            "accion": "ACEPTAR",
            "valor": "Between 1 September 1883 and 31 August 1884",
        },
        headers=cabeceras_admin,
    )

    assert respuesta.status_code == 422
    assert "un solo año" in respuesta.json()["mensaje"]


def test_el_anio_sale_de_una_fecha_completa(
    cliente: TestClient, cabeceras_admin: dict[str, str], app
) -> None:
    cuerpo = _importar_con_dudas(cliente, cabeceras_admin, app)
    anio = next(p for p in cuerpo["pendientes"] if p["campo"] == "anioNacimiento")

    respuesta = cliente.patch(
        f"/api/v1/reviews/{anio['id']}",
        json={"accion": "ACEPTAR", "valor": "31 July 1926"},
        headers=cabeceras_admin,
    )

    assert respuesta.status_code == 200, respuesta.text
    assert respuesta.json()["personaje"]["anioNacimiento"] == 1926


def test_un_valor_invalido_no_se_acepta(
    cliente: TestClient, cabeceras_admin: dict[str, str], app
) -> None:
    cuerpo = _importar_con_dudas(cliente, cabeceras_admin, app)
    casa = next(p for p in cuerpo["pendientes"] if p["campo"] == "casa")

    respuesta = cliente.patch(
        f"/api/v1/reviews/{casa['id']}",
        json={"accion": "ACEPTAR", "valor": "Beauxbatons"},
        headers=cabeceras_admin,
    )

    assert respuesta.status_code == 422
    assert "Casa no válida" in respuesta.json()["mensaje"]


def test_solo_se_guardan_los_alias_que_se_aceptan(
    cliente: TestClient, cabeceras_admin: dict[str, str], app
) -> None:
    ficha = registro(
        name="Harry Potter", house="Gryffindor", alias_names=["The Boy Who Lived", "x" * 70]
    )
    app.state.contenedor.servicio_importacion._cliente = ClienteFalso(ficha)
    cuerpo = _importar(cliente, cabeceras_admin, slug="harry-potter").json()
    pendientes = [p for p in cuerpo["pendientes"] if p["campo"] == "alias"]
    assert len(pendientes) == 2

    primero = cliente.patch(
        f"/api/v1/reviews/{pendientes[0]['id']}",
        json={"accion": "ACEPTAR", "valor": "Neville Longbottom"},
        headers=cabeceras_admin,
    )

    assert primero.status_code == 200, primero.text
    assert primero.json()["personaje"]["alias"] == ["Neville Longbottom"]

    segundo = cliente.patch(
        f"/api/v1/reviews/{pendientes[1]['id']}",
        json={"accion": "ACEPTAR", "valor": "El elegido"},
        headers=cabeceras_admin,
    )

    assert segundo.status_code == 200, segundo.text
    assert segundo.json()["personaje"]["alias"] == ["Neville Longbottom", "El elegido"]


def test_aceptar_un_dato_del_perfil_lo_guarda_en_su_campo(
    cliente: TestClient, cabeceras_admin: dict[str, str], app
) -> None:
    ficha = registro(
        name="Nymphadora Tonks",
        house="Hufflepuff",
        species="Humano",
        blood_status="half-blood",
        gender="otro",
    )
    app.state.contenedor.servicio_importacion._cliente = ClienteFalso(ficha)
    cuerpo = _importar(cliente, cabeceras_admin, slug="tonks").json()
    pendiente = next(p for p in cuerpo["pendientes"] if p["campo"] == "genero")

    respuesta = cliente.patch(
        f"/api/v1/reviews/{pendiente['id']}",
        json={"accion": "ACEPTAR", "valor": "Femenino"},
        headers=cabeceras_admin,
    )

    assert respuesta.status_code == 200, respuesta.text
    personaje = respuesta.json()["personaje"]
    assert personaje["genero"] == "Femenino"
    assert personaje["especie"] == "Humano"
    assert personaje["linaje"] == "Mestizo"


def test_descartar_no_toca_la_ficha(
    cliente: TestClient, cabeceras_admin: dict[str, str], app
) -> None:
    cuerpo = _importar_con_dudas(cliente, cabeceras_admin, app)
    casa = next(p for p in cuerpo["pendientes"] if p["campo"] == "casa")

    respuesta = cliente.patch(
        f"/api/v1/reviews/{casa['id']}",
        json={"accion": "DESCARTAR"},
        headers=cabeceras_admin,
    )

    assert respuesta.status_code == 200
    assert respuesta.json()["revision"]["estado"] == "DESCARTADO"
    assert respuesta.json()["personaje"] is None
    ficha = cliente.get("/api/v1/characters").json()["elementos"][0]
    detalle = cliente.get(f"/api/v1/characters/{ficha['id']}").json()
    assert detalle["casa"] == "Sin casa"


def test_reimportar_no_duplica_ni_repite_lo_resuelto(
    cliente: TestClient, cabeceras_admin: dict[str, str], app
) -> None:
    cuerpo = _importar_con_dudas(cliente, cabeceras_admin, app)
    casa = next(p for p in cuerpo["pendientes"] if p["campo"] == "casa")
    cliente.patch(
        f"/api/v1/reviews/{casa['id']}",
        json={"accion": "ACEPTAR", "valor": "Slytherin"},
        headers=cabeceras_admin,
    )

    # Mismo registro, forzando la reimportación: el pendiente ya existe.
    _importar(cliente, cabeceras_admin, slug="dobby", forzarOrigen=True)

    assert len(_revisiones(cliente, cabeceras_admin, estado="PENDIENTE")) == 1
    todas = _revisiones(cliente, cabeceras_admin)
    assert len(todas) == 2
    assert any(revision["estado"] == "ACEPTADO" for revision in todas)


def test_no_se_puede_resolver_dos_veces(
    cliente: TestClient, cabeceras_admin: dict[str, str], app
) -> None:
    cuerpo = _importar_con_dudas(cliente, cabeceras_admin, app)
    casa = next(p for p in cuerpo["pendientes"] if p["campo"] == "casa")
    cliente.patch(
        f"/api/v1/reviews/{casa['id']}",
        json={"accion": "DESCARTAR"},
        headers=cabeceras_admin,
    )

    repetida = cliente.patch(
        f"/api/v1/reviews/{casa['id']}",
        json={"accion": "DESCARTAR"},
        headers=cabeceras_admin,
    )

    assert repetida.status_code == 409


def test_solo_el_admin_revisa(
    cliente: TestClient, cabeceras_auror: dict[str, str], cabeceras_visitante: dict[str, str]
) -> None:
    assert cliente.get("/api/v1/reviews").status_code == 401
    assert cliente.get("/api/v1/reviews", headers=cabeceras_visitante).status_code == 403
    assert cliente.get("/api/v1/reviews", headers=cabeceras_auror).status_code == 403
