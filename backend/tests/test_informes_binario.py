"""Informe agregado e instantánea binaria."""

from __future__ import annotations

from collections.abc import Callable
from uuid import uuid4

from app.servicios.binario import desempaquetar
from fastapi.testclient import TestClient


def test_informe_agrega_por_casa_y_rol(
    cliente: TestClient, cabeceras_admin: dict[str, str], crear_personaje: Callable[..., dict]
) -> None:
    crear_personaje(nombre="Harry Potter", casa="Gryffindor", rol="Estudiante")
    crear_personaje(nombre="Albus Dumbledore", casa="Gryffindor", rol="Director")
    crear_personaje(nombre="Luna Lovegood", casa="Ravenclaw", rol="Estudiante")

    respuesta = cliente.get("/api/v1/informes/anuario", headers=cabeceras_admin)

    assert respuesta.status_code == 200
    cuerpo = respuesta.json()
    assert cuerpo["total"] == 3
    assert len(cuerpo["porCasa"]) == 5
    assert next(f for f in cuerpo["porCasa"] if f["casa"] == "Gryffindor")["total"] == 2
    assert cuerpo["porRol"][0] == {"rol": "Estudiante", "total": 2}
    assert cuerpo["conRetrato"] == 0


def test_informe_exige_rol_editor(
    cliente: TestClient, cabeceras_visitante: dict[str, str]
) -> None:
    assert (
        cliente.get("/api/v1/informes/anuario", headers=cabeceras_visitante).status_code == 403
    )


def test_binario_es_msgpack_versionado(
    cliente: TestClient, crear_personaje: Callable[..., dict]
) -> None:
    personaje = crear_personaje(
        nombre="Newt Scamander", casa="Hufflepuff", rol="Magizoólogo"
    )

    respuesta = cliente.get(f"/api/v1/personajes/{personaje['id']}/binario")

    assert respuesta.status_code == 200
    assert respuesta.headers["content-type"] == "application/msgpack"
    sobre = desempaquetar(respuesta.content)
    assert sobre["version"] == 1
    assert sobre["esquema"] == "anuario.personaje"
    assert sobre["personaje"]["slug"] == "newt-scamander"
    assert sobre["personaje"]["casa"] == "Hufflepuff"


def test_binario_de_personaje_inexistente(cliente: TestClient) -> None:
    respuesta = cliente.get(f"/api/v1/personajes/{uuid4()}/binario")

    assert respuesta.status_code == 404
