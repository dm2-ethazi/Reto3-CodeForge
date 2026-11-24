"""Base XML nativa a través de la API (doble en memoria)."""

from __future__ import annotations

from collections.abc import Callable

from fastapi.testclient import TestClient


def test_el_alta_genera_el_documento_xml(
    cliente: TestClient, crear_personaje: Callable[..., dict]
) -> None:
    crear_personaje(
        nombre="Albus Dumbledore",
        casa="Gryffindor",
        rol="Director",
        alias=["Dumbledore"],
        varita={"madera": "sauco", "nucleo": "pluma de fénix", "longitudCm": 38.0},
    )

    respuesta = cliente.get("/api/v1/xml/personajes/albus-dumbledore")

    assert respuesta.status_code == 200
    assert "application/xml" in respuesta.headers["content-type"]
    assert "<nombre>Albus Dumbledore</nombre>" in respuesta.text
    assert 'madera="sauco"' in respuesta.text
    assert 'longitud_cm="38.0"' in respuesta.text


def test_listado_xml_por_casa(
    cliente: TestClient, crear_personaje: Callable[..., dict]
) -> None:
    crear_personaje(nombre="Harry Potter", casa="Gryffindor")
    crear_personaje(nombre="Draco Malfoy", casa="Slytherin")

    gryffindor = cliente.get("/api/v1/xml/personajes", params={"casa": "Gryffindor"})

    assert gryffindor.status_code == 200
    assert "harry-potter" in gryffindor.text
    assert "draco-malfoy" not in gryffindor.text


def test_documento_inexistente(cliente: TestClient) -> None:
    respuesta = cliente.get("/api/v1/xml/personajes/nadie")

    assert respuesta.status_code == 404
    assert respuesta.json()["codigo"] == "NO_ENCONTRADO"


def test_modificacion_persistente_del_rol(
    cliente: TestClient, cabeceras_admin: dict[str, str], crear_personaje: Callable[..., dict]
) -> None:
    crear_personaje(nombre="Severus Snape", rol="Profesor de Pociones")

    respuesta = cliente.put(
        "/api/v1/xml/personajes/severus-snape",
        json={"rol": "Director"},
        headers=cabeceras_admin,
    )

    assert respuesta.status_code == 200
    assert "<rol>Director</rol>" in respuesta.text
    assert "<rol>Director</rol>" in cliente.get("/api/v1/xml/personajes/severus-snape").text


def test_modificacion_con_rol_vacio_no_valida(
    cliente: TestClient, cabeceras_admin: dict[str, str], crear_personaje: Callable[..., dict]
) -> None:
    crear_personaje(nombre="Horace Slughorn")

    respuesta = cliente.put(
        "/api/v1/xml/personajes/horace-slughorn",
        json={"rol": ""},
        headers=cabeceras_admin,
    )

    assert respuesta.status_code == 422
    assert respuesta.json()["codigo"] == "VALIDACION"


def test_modificacion_de_documento_inexistente(
    cliente: TestClient, cabeceras_admin: dict[str, str]
) -> None:
    respuesta = cliente.put(
        "/api/v1/xml/personajes/nadie", json={"rol": "Director"}, headers=cabeceras_admin
    )

    assert respuesta.status_code == 404


def test_el_auror_no_modifica_xml(
    cliente: TestClient, cabeceras_auror: dict[str, str], crear_personaje: Callable[..., dict]
) -> None:
    crear_personaje(nombre="Pomona Sprout")

    respuesta = cliente.put(
        "/api/v1/xml/personajes/pomona-sprout",
        json={"rol": "Directora"},
        headers=cabeceras_auror,
    )

    assert respuesta.status_code == 403


def test_consulta_con_actualizacion_se_rechaza_antes_de_llegar_a_basex(
    cliente: TestClient, cabeceras_admin: dict[str, str]
) -> None:
    respuesta = cliente.post(
        "/api/v1/xml/consulta",
        json={"xquery": "replace value of node $doc/rol with 'Director'"},
        headers=cabeceras_admin,
    )

    assert respuesta.status_code == 422
    assert respuesta.json()["codigo"] == "VALIDACION"


def test_consulta_libre_sin_basex_nativa_responde_503(
    cliente: TestClient, cabeceras_admin: dict[str, str]
) -> None:
    respuesta = cliente.post(
        "/api/v1/xml/consulta",
        json={"xquery": "count(collection('anuario/personajes'))"},
        headers=cabeceras_admin,
    )

    assert respuesta.status_code == 503
    assert respuesta.json()["codigo"] == "BASE_XML_NO_DISPONIBLE"
