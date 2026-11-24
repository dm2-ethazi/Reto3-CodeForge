"""Ingesta de PotterDB con un cliente falso: sin red en las pruebas."""

from __future__ import annotations

from typing import Any
from uuid import uuid4

from app.core.errors import ApiError
from app.modelos.dominio import Importacion
from fastapi.testclient import TestClient


def registro(
    slug: str,
    nombre: str,
    casa: str | None = "Gryffindor",
    **atributos: Any,
) -> dict[str, Any]:
    return {
        "id": slug,
        "type": "character",
        "attributes": {
            "slug": slug,
            "name": nombre,
            "house": casa,
            "alias_names": [],
            "wands": [],
            "jobs": [],
            "titles": [],
            **atributos,
        },
    }


class ClienteFalso:
    """Devuelve las páginas preparadas por la prueba."""

    def __init__(self, paginas: list[tuple[int, list[dict[str, Any]]]]) -> None:
        self._paginas = paginas

    def paginas(self):
        yield from self._paginas


class ClienteRoto:
    def paginas(self):
        raise ApiError("IMPORTACION_ERROR", "PotterDB no responde.", 502)


def test_importacion_completa_con_checkpoint(
    cliente: TestClient, cabeceras_admin: dict[str, str], app
) -> None:
    contenedor = app.state.contenedor
    contenedor.servicio_importacion._cliente = ClienteFalso(
        [
            (1, [registro("harry-potter", "Harry Potter"), registro("draco-malfoy", "Draco Malfoy", "Slytherin")]),
            (2, [registro("luna-lovegood", "Luna Lovegood", "Ravenclaw"), {"id": "roto", "attributes": {"house": "x"}}]),
        ]
    )

    lanzada = cliente.post("/api/v1/importacion/potterdb", headers=cabeceras_admin)

    assert lanzada.status_code == 202
    estado = cliente.get(
        f"/api/v1/importacion/{lanzada.json()['id']}", headers=cabeceras_admin
    )
    assert estado.status_code == 200
    cuerpo = estado.json()
    assert cuerpo["estado"] == "OK"
    assert cuerpo["registros"] == 3
    assert cuerpo["descartados"] == 1
    assert cuerpo["ultimaPagina"] == 2
    assert cuerpo["finalizadaEn"]

    assert cliente.get("/api/v1/personajes").json()["total"] == 3
    assert cliente.get("/api/v1/xml/personajes/harry-potter").status_code == 200
    instantaneas = list(app.state.ajustes.instantaneas_dir.glob("*.msgpack"))
    assert instantaneas


def test_reimportar_no_duplica_y_conserva_lo_del_anuario(
    cliente: TestClient, cabeceras_admin: dict[str, str], app
) -> None:
    contenedor = app.state.contenedor
    paginas = [(1, [registro("harry-potter", "Harry Potter")])]
    contenedor.servicio_importacion._cliente = ClienteFalso(paginas)

    cliente.post("/api/v1/importacion/potterdb", headers=cabeceras_admin)
    personaje = cliente.get("/api/v1/personajes").json()["elementos"][0]
    cliente.put(
        f"/api/v1/personajes/{personaje['id']}/ubicacion-muggle",
        json={"latitud": 51.5, "longitud": -0.12, "nombreLugar": "King's Cross"},
        headers=cabeceras_admin,
    )

    segunda = cliente.post("/api/v1/importacion/potterdb", headers=cabeceras_admin)
    estado = cliente.get(
        f"/api/v1/importacion/{segunda.json()['id']}", headers=cabeceras_admin
    ).json()

    assert estado["estado"] == "OK"
    assert cliente.get("/api/v1/personajes").json()["total"] == 1
    detalle = cliente.get(f"/api/v1/personajes/{personaje['id']}").json()
    assert detalle["ubicacionMuggle"]["nombreLugar"] == "King's Cross"


def test_una_importacion_activa_bloquea_la_siguiente(
    cliente: TestClient, cabeceras_admin: dict[str, str], app
) -> None:
    app.state.contenedor.importaciones.crear(Importacion())

    respuesta = cliente.post("/api/v1/importacion/potterdb", headers=cabeceras_admin)

    assert respuesta.status_code == 409
    assert respuesta.json()["codigo"] == "IMPORTACION_EN_CURSO"


def test_importacion_que_falla_deja_el_estado_en_error(
    cliente: TestClient, cabeceras_admin: dict[str, str], app
) -> None:
    app.state.contenedor.servicio_importacion._cliente = ClienteRoto()

    lanzada = cliente.post("/api/v1/importacion/potterdb", headers=cabeceras_admin)
    estado = cliente.get(
        f"/api/v1/importacion/{lanzada.json()['id']}", headers=cabeceras_admin
    ).json()

    assert estado["estado"] == "ERROR"
    assert estado["mensaje"] == "PotterDB no responde."


def test_importacion_inexistente(cliente: TestClient, cabeceras_admin: dict[str, str]) -> None:
    respuesta = cliente.get(f"/api/v1/importacion/{uuid4()}", headers=cabeceras_admin)

    assert respuesta.status_code == 404


def test_solo_el_admin_importa(
    cliente: TestClient,
    cabeceras_auror: dict[str, str],
    cabeceras_visitante: dict[str, str],
) -> None:
    assert cliente.post("/api/v1/importacion/potterdb", headers=cabeceras_auror).status_code == 403
    assert cliente.post("/api/v1/importacion/potterdb").status_code == 401
    assert cliente.get(f"/api/v1/importacion/{uuid4()}", headers=cabeceras_visitante).status_code == 403


def test_el_cliente_real_usa_el_enlace_next(monkeypatch) -> None:
    """El cliente de PotterDB sigue ``links.next`` y respeta el máximo de páginas."""
    from app.core.config import Ajustes
    from app.servicios.importacion import ClientePotterDB

    llamadas: list[str] = []

    class Respuesta:
        def __init__(self, datos: dict[str, Any]) -> None:
            self.status_code = 200
            self._datos = datos

        def json(self) -> dict[str, Any]:
            return self._datos

    class HttpFalso:
        def get(self, url: str, headers: dict[str, str]) -> Respuesta:
            llamadas.append(url)
            if len(llamadas) == 1:
                return Respuesta(
                    {"data": [{"id": "1"}], "links": {"next": "http://x/characters?page=2"}}
                )
            return Respuesta({"data": [{"id": "2"}], "links": {"next": None}})

    ajustes = Ajustes(
        potterdb_url="http://x",
        potterdb_tamano_pagina=1,
        potterdb_pausa_s=0,
        potterdb_max_paginas=2,
    )
    cliente_potterdb = ClientePotterDB(ajustes, HttpFalso())  # type: ignore[arg-type]

    paginas = list(cliente_potterdb.paginas())

    assert [numero for numero, _ in paginas] == [1, 2]
    assert llamadas[0].endswith("page[size]=1")
    assert llamadas[1] == "http://x/characters?page=2"


def test_el_cliente_reintenta_ante_un_429() -> None:
    from app.core.config import Ajustes
    from app.servicios.importacion import ClientePotterDB

    intentos: list[int] = []

    class Respuesta:
        def __init__(self, status_code: int) -> None:
            self.status_code = status_code

        def json(self) -> dict[str, Any]:
            return {"data": [], "links": {"next": None}}

    class HttpFalso:
        def get(self, url: str, headers: dict[str, str]) -> Respuesta:
            intentos.append(1)
            return Respuesta(429 if len(intentos) == 1 else 200)

    ajustes = Ajustes(potterdb_pausa_s=0, potterdb_reintentos=2)
    cliente_potterdb = ClientePotterDB(ajustes, HttpFalso())  # type: ignore[arg-type]

    paginas = list(cliente_potterdb.paginas())

    assert len(intentos) == 2
    assert paginas == [(1, [])]
