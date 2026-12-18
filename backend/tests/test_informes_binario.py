"""Informe agregado y sobre binario de la caché."""

from __future__ import annotations

from collections.abc import Callable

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


def test_el_sobre_anu_lleva_las_cinco_claves(
    cliente: TestClient, crear_personaje: Callable[..., dict], app
) -> None:
    crear_personaje(nombre="Newt Scamander", casa="Hufflepuff", rol="Magizoólogo")
    crear_personaje(nombre="Tina Goldstein", casa="Sin casa")

    respuesta = cliente.get("/api/v1/cache/anu")

    assert respuesta.status_code == 200
    assert respuesta.headers["content-type"] == "application/octet-stream"
    assert respuesta.headers["etag"]
    sobre = desempaquetar(respuesta.content)
    assert set(sobre) == {"version", "generadoEn", "total", "personajes", "sha256"}
    assert sobre["version"] == 1
    assert sobre["total"] == 2
    assert len(str(sobre["sha256"])) == 64
    assert respuesta.headers["X-Anuario-Sha256"] == sobre["sha256"]
    slugs = {ficha["slug"] for ficha in sobre["personajes"]}
    assert slugs == {"newt-scamander", "tina-goldstein"}
    assert (app.state.ajustes.exportaciones_dir / "anuario.anu").exists()


def test_el_estado_resume_el_mismo_sobre(
    cliente: TestClient, crear_personaje: Callable[..., dict]
) -> None:
    crear_personaje(nombre="Queenie Goldstein")

    respuesta = cliente.get("/api/v1/cache/anu/estado")

    assert respuesta.status_code == 200
    cuerpo = respuesta.json()
    assert cuerpo["version"] == 1
    assert cuerpo["total"] == 1
    assert len(cuerpo["sha256"]) == 64
    assert cuerpo["generadoEn"]


def test_el_etag_permite_no_descargar_el_sobre(
    cliente: TestClient, crear_personaje: Callable[..., dict]
) -> None:
    crear_personaje(nombre="Jacob Kowalski")
    primero = cliente.get("/api/v1/cache/anu")
    etiqueta = primero.headers["etag"]

    segundo = cliente.get("/api/v1/cache/anu", headers={"If-None-Match": etiqueta})

    assert segundo.status_code == 304
