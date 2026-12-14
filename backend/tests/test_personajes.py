"""Catálogo: alta, búsqueda, filtros, edición, baja lógica y ubicación."""

from __future__ import annotations

from collections.abc import Callable
from uuid import uuid4

from fastapi.testclient import TestClient


def test_alta_genera_slug_y_devuelve_location(
    cliente: TestClient, cabeceras_admin: dict[str, str]
) -> None:
    respuesta = cliente.post(
        "/api/v1/characters",
        json={"nombre": "  Albus   Dumbledore ", "casa": "Gryffindor", "rol": "Director"},
        headers=cabeceras_admin,
    )

    assert respuesta.status_code == 201
    assert respuesta.headers["Location"].startswith("/api/v1/characters/")
    cuerpo = respuesta.json()
    assert cuerpo["slug"] == "albus-dumbledore"
    assert cuerpo["casa"] == "Gryffindor"
    assert cuerpo["ubicacionMuggle"] is None
    assert "datosOrigen" not in cuerpo


def test_alias_se_deduplican_y_ordenan(crear_personaje: Callable[..., dict]) -> None:
    personaje = crear_personaje(
        nombre="Severus Snape", alias=["Snape", " snape ", "El príncipe mestizo"]
    )

    assert personaje["alias"] == ["Snape", "El príncipe mestizo"]


def test_slug_duplicado_devuelve_409(
    cliente: TestClient, cabeceras_admin: dict[str, str]
) -> None:
    cuerpo = {"nombre": "Minerva McGonagall"}
    assert cliente.post("/api/v1/characters", json=cuerpo, headers=cabeceras_admin).status_code == 201

    repetido = cliente.post("/api/v1/characters", json=cuerpo, headers=cabeceras_admin)

    assert repetido.status_code == 409
    assert repetido.json()["codigo"] == "CONFLICTO_SLUG"


def test_detalle_de_un_id_inexistente(cliente: TestClient) -> None:
    respuesta = cliente.get(f"/api/v1/characters/{uuid4()}")

    assert respuesta.status_code == 404
    assert respuesta.json()["codigo"] == "NO_ENCONTRADO"


def test_parche_cambia_rol_y_lugar_de_nacimiento(
    cliente: TestClient, cabeceras_admin: dict[str, str], crear_personaje: Callable[..., dict]
) -> None:
    personaje = crear_personaje(nombre="Remus Lupin", rol="Profesor")

    respuesta = cliente.patch(
        f"/api/v1/characters/{personaje['id']}",
        json={"rol": "Profesor de Defensa", "lugar_nacimiento": "Hogwarts"},
        headers=cabeceras_admin,
    )

    assert respuesta.status_code == 200
    assert respuesta.json()["rol"] == "Profesor de Defensa"
    assert respuesta.json()["lugarNacimiento"] == "Hogwarts"
    assert respuesta.json()["slug"] == "remus-lupin"


def test_parche_sin_campos_no_falla(
    cliente: TestClient, cabeceras_admin: dict[str, str], crear_personaje: Callable[..., dict]
) -> None:
    personaje = crear_personaje(nombre="Sybill Trelawney")

    respuesta = cliente.patch(
        f"/api/v1/characters/{personaje['id']}", json={}, headers=cabeceras_admin
    )

    assert respuesta.status_code == 200
    assert respuesta.json()["nombre"] == "Sybill Trelawney"


def test_filtros_y_orden(
    cliente: TestClient, crear_personaje: Callable[..., dict]
) -> None:
    crear_personaje(nombre="Harry Potter", casa="Gryffindor", rol="Estudiante")
    crear_personaje(nombre="Draco Malfoy", casa="Slytherin", rol="Estudiante")
    crear_personaje(nombre="Albus Dumbledore", casa="Gryffindor", rol="Director")

    por_casa = cliente.get("/api/v1/characters", params={"casa": "Gryffindor"}).json()
    assert por_casa["total"] == 2

    por_rol = cliente.get("/api/v1/characters", params={"rol": "director"}).json()
    assert por_rol["total"] == 1
    assert por_rol["elementos"][0]["nombre"] == "Albus Dumbledore"

    busqueda = cliente.get("/api/v1/characters", params={"q": "malfoy"}).json()
    assert busqueda["total"] == 1

    descendente = cliente.get("/api/v1/characters", params={"orden": "-nombre"}).json()
    assert [fila["nombre"] for fila in descendente["elementos"]] == [
        "Harry Potter",
        "Draco Malfoy",
        "Albus Dumbledore",
    ]


def test_sin_casa_se_acepta_con_y_sin_espacio(
    cliente: TestClient, crear_personaje: Callable[..., dict]
) -> None:
    crear_personaje(nombre="Dobby", casa="SinCasa", rol="Personal")

    con_espacio = cliente.get("/api/v1/characters", params={"casa": "Sin casa"})
    sin_espacio = cliente.get("/api/v1/characters", params={"casa": "SinCasa"})

    assert con_espacio.status_code == 200
    assert sin_espacio.status_code == 200
    assert sin_espacio.json()["total"] == con_espacio.json()["total"] == 1
    assert sin_espacio.json()["elementos"][0]["casa"] == "Sin casa"


def test_paginacion(
    cliente: TestClient, crear_personaje: Callable[..., dict]
) -> None:
    for indice in range(5):
        crear_personaje(nombre=f"Personaje {indice}")

    primera = cliente.get("/api/v1/characters", params={"page": 1, "tamano": 2}).json()
    segunda = cliente.get("/api/v1/characters", params={"page": 2, "tamano": 2}).json()

    assert primera["paginas"] == 3
    assert len(primera["elementos"]) == 2
    assert len(segunda["elementos"]) == 2
    assert {fila["id"] for fila in primera["elementos"]}.isdisjoint(
        {fila["id"] for fila in segunda["elementos"]}
    )


def test_orden_no_admitido(cliente: TestClient) -> None:
    respuesta = cliente.get("/api/v1/characters", params={"orden": "edad"})

    assert respuesta.status_code == 422
    assert respuesta.json()["codigo"] == "VALIDACION"
    assert "Orden no admitido" in respuesta.json()["mensaje"]


def test_tamano_por_encima_del_maximo(cliente: TestClient) -> None:
    respuesta = cliente.get("/api/v1/characters", params={"tamano": 101})

    assert respuesta.status_code == 422
    assert respuesta.json()["codigo"] == "VALIDACION"


def test_pagina_cero(cliente: TestClient) -> None:
    respuesta = cliente.get("/api/v1/characters", params={"page": 0})

    assert respuesta.status_code == 422


def test_casa_fuera_del_dominio(cliente: TestClient) -> None:
    respuesta = cliente.get("/api/v1/characters", params={"casa": "Beauxbatons"})

    assert respuesta.status_code == 422
    assert respuesta.json()["codigo"] == "VALIDACION"


def test_baja_logica_y_reutilizacion_del_slug(
    cliente: TestClient,
    cabeceras_admin: dict[str, str],
    crear_personaje: Callable[..., dict],
) -> None:
    personaje = crear_personaje(nombre="Dobby")

    borrado = cliente.delete(f"/api/v1/characters/{personaje['id']}", headers=cabeceras_admin)
    assert borrado.status_code == 204

    assert cliente.get(f"/api/v1/characters/{personaje['id']}").status_code == 404
    assert cliente.get("/api/v1/characters").json()["total"] == 0

    recreado = cliente.post(
        "/api/v1/characters", json={"nombre": "Dobby"}, headers=cabeceras_admin
    )
    assert recreado.status_code == 201


def test_ubicacion_muggle(
    cliente: TestClient, cabeceras_admin: dict[str, str], crear_personaje: Callable[..., dict]
) -> None:
    personaje = crear_personaje(nombre="Newt Scamander")

    respuesta = cliente.put(
        f"/api/v1/characters/{personaje['id']}/ubicacion",
        json={"latitud": 51.5073999, "longitud": -0.1278, "nombreLugar": "King's Cross"},
        headers=cabeceras_admin,
    )

    assert respuesta.status_code == 200
    ubicacion = respuesta.json()["ubicacionMuggle"]
    assert ubicacion["latitud"] == 51.5074
    assert ubicacion["nombreLugar"] == "King's Cross"


def test_ubicacion_fuera_de_rango(
    cliente: TestClient, cabeceras_admin: dict[str, str], crear_personaje: Callable[..., dict]
) -> None:
    personaje = crear_personaje(nombre="Nymphadora Tonks")

    respuesta = cliente.put(
        f"/api/v1/characters/{personaje['id']}/ubicacion",
        json={"latitud": 120, "longitud": 0, "nombreLugar": "Ningún sitio"},
        headers=cabeceras_admin,
    )

    assert respuesta.status_code == 422
    assert respuesta.json()["codigo"] == "VALIDACION"


def test_casas_devuelve_las_cinco_siempre(
    cliente: TestClient, crear_personaje: Callable[..., dict]
) -> None:
    crear_personaje(nombre="Cedric Diggory", casa="Hufflepuff")

    casas = cliente.get("/api/v1/casas").json()["casas"]

    assert len(casas) == 5
    assert {fila["casa"] for fila in casas} == {
        "Gryffindor",
        "Slytherin",
        "Ravenclaw",
        "Hufflepuff",
        "Sin casa",
    }
    assert next(fila for fila in casas if fila["casa"] == "Hufflepuff")["total"] == 1
