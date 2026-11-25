"""Relleno puntual de PotterDB con un cliente falso: sin red en las pruebas."""

from __future__ import annotations

from typing import Any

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
    """Devuelve la ficha o la lista que prepare cada prueba."""

    def __init__(
        self,
        detalle: dict[str, Any] | None = None,
        busqueda: list[dict[str, Any]] | None = None,
    ) -> None:
        self._detalle = detalle
        self._busqueda = busqueda or []

    def detalle(self, slug: str) -> dict[str, Any] | None:
        return self._detalle

    def buscar(self, texto: str | None, casa: str | None, maximo: int) -> list[dict[str, Any]]:
        return self._busqueda[:maximo]


def _importar(cliente: TestClient, cabeceras: dict[str, str], **cuerpo: Any):
    return cliente.post("/api/v1/import/potterdb", json=cuerpo, headers=cabeceras)


def test_la_importacion_puntual_crea_la_ficha_y_su_xml(
    cliente: TestClient, cabeceras_admin: dict[str, str], app
) -> None:
    app.state.contenedor.servicio_importacion._cliente = ClienteFalso(
        detalle=registro("harry-potter", "Harry Potter")
    )

    respuesta = _importar(cliente, cabeceras_admin, slug="harry-potter")

    assert respuesta.status_code == 200
    cuerpo = respuesta.json()
    assert cuerpo["importados"] == 1
    assert cuerpo["actualizados"] == 0
    assert cliente.get("/api/v1/characters").json()["total"] == 1
    assert cliente.get("/api/v1/xml/characters/harry-potter").status_code == 200


def test_reimportar_la_misma_ficha_no_vuelve_a_escribir(
    cliente: TestClient, cabeceras_admin: dict[str, str], app
) -> None:
    ficha = registro("luna-lovegood", "Luna Lovegood", "Ravenclaw")
    app.state.contenedor.servicio_importacion._cliente = ClienteFalso(detalle=ficha)

    _importar(cliente, cabeceras_admin, slug="luna-lovegood")
    segunda = _importar(cliente, cabeceras_admin, slug="luna-lovegood")

    assert segunda.json()["reutilizados"] == 1
    assert segunda.json()["actualizados"] == 0


def test_la_reimportacion_conserva_el_campo_editado(
    cliente: TestClient, cabeceras_admin: dict[str, str], app
) -> None:
    app.state.contenedor.servicio_importacion._cliente = ClienteFalso(
        detalle=registro("draco-malfoy", "Draco Malfoy", "Slytherin")
    )
    _importar(cliente, cabeceras_admin, slug="draco-malfoy")
    personaje = cliente.get("/api/v1/characters").json()["elementos"][0]
    cliente.patch(
        f"/api/v1/characters/{personaje['id']}",
        json={"rol": "Prefecto"},
        headers=cabeceras_admin,
    )

    # El origen cambia el nombre: lo demás entra, el rol editado se conserva.
    app.state.contenedor.servicio_importacion._cliente = ClienteFalso(
        detalle=registro("draco-malfoy", "Draco Lucius Malfoy", "Slytherin")
    )
    respuesta = _importar(cliente, cabeceras_admin, slug="draco-malfoy")

    cuerpo = respuesta.json()
    assert cuerpo["conservados"] == 1
    detalle = cliente.get(f"/api/v1/characters/{personaje['id']}").json()
    assert detalle["nombre"] == "Draco Lucius Malfoy"
    assert detalle["rol"] == "Prefecto"


def test_forzar_origen_pisa_lo_editado(
    cliente: TestClient, cabeceras_admin: dict[str, str], app
) -> None:
    app.state.contenedor.servicio_importacion._cliente = ClienteFalso(
        detalle=registro("ginny-weasley", "Ginny Weasley")
    )
    _importar(cliente, cabeceras_admin, slug="ginny-weasley")
    personaje = cliente.get("/api/v1/characters").json()["elementos"][0]
    cliente.patch(
        f"/api/v1/characters/{personaje['id']}",
        json={"nombre": "Ginevra Weasley"},
        headers=cabeceras_admin,
    )
    app.state.contenedor.servicio_importacion._cliente = ClienteFalso(
        detalle=registro("ginny-weasley", "Ginny Weasley", rol="Deportista")
    )

    respuesta = _importar(cliente, cabeceras_admin, slug="ginny-weasley", forzarOrigen=True)

    assert respuesta.json()["actualizados"] == 1
    detalle = cliente.get(f"/api/v1/characters/{personaje['id']}").json()
    assert detalle["nombre"] == "Ginny Weasley"


def test_varias_coincidencias_devuelven_candidatos_sin_guardar(
    cliente: TestClient, cabeceras_admin: dict[str, str], app
) -> None:
    app.state.contenedor.servicio_importacion._cliente = ClienteFalso(
        busqueda=[
            registro("harry-potter", "Harry Potter"),
            registro("harry-potter-padre", "Harry Potter (padre)"),
        ]
    )

    respuesta = _importar(cliente, cabeceras_admin, busqueda="Harry Potter")

    assert respuesta.status_code == 200
    assert len(respuesta.json()["candidatos"]) == 2
    assert respuesta.json()["importados"] == 0
    assert cliente.get("/api/v1/characters").json()["total"] == 0


def test_una_busqueda_con_un_solo_resultado_importa(
    cliente: TestClient, cabeceras_admin: dict[str, str], app
) -> None:
    app.state.contenedor.servicio_importacion._cliente = ClienteFalso(
        busqueda=[registro("newt-scamander", "Newt Scamander", "Hufflepuff")]
    )

    respuesta = _importar(cliente, cabeceras_admin, busqueda="Newt")

    assert respuesta.json()["importados"] == 1


def test_sin_criterios_es_un_error_de_validacion(
    cliente: TestClient, cabeceras_admin: dict[str, str], app
) -> None:
    app.state.contenedor.servicio_importacion._cliente = ClienteFalso()

    respuesta = _importar(cliente, cabeceras_admin)

    assert respuesta.status_code == 422
    assert respuesta.json()["codigo"] == "VALIDACION"


def test_una_ficha_que_no_existe_en_potterdb(
    cliente: TestClient, cabeceras_admin: dict[str, str], app
) -> None:
    app.state.contenedor.servicio_importacion._cliente = ClienteFalso(detalle=None)

    respuesta = _importar(cliente, cabeceras_admin, slug="nadie")

    assert respuesta.status_code == 404
    assert respuesta.json()["codigo"] == "NO_ENCONTRADO"


def test_solo_el_admin_importa(
    cliente: TestClient,
    cabeceras_auror: dict[str, str],
    cabeceras_visitante: dict[str, str],
) -> None:
    cuerpo = {"slug": "harry-potter"}
    assert cliente.post("/api/v1/import/potterdb", json=cuerpo, headers=cabeceras_auror).status_code == 403
    assert cliente.post("/api/v1/import/potterdb", json=cuerpo).status_code == 401
    assert cliente.post("/api/v1/import/potterdb", json=cuerpo, headers=cabeceras_visitante).status_code == 403


def test_el_cliente_real_reintenta_ante_un_429() -> None:
    from app.core.config import Ajustes
    from app.servicios.importacion import ClientePotterDB

    intentos: list[int] = []

    class Respuesta:
        def __init__(self, status_code: int) -> None:
            self.status_code = status_code

        def json(self) -> dict[str, Any]:
            return {"data": []}

    class HttpFalso:
        def get(self, url: str, params: dict[str, Any] | None, headers: dict[str, str]) -> Respuesta:
            intentos.append(1)
            return Respuesta(429 if len(intentos) == 1 else 200)

    ajustes = Ajustes(potterdb_pausa_s=0, potterdb_reintentos=2)
    cliente_potterdb = ClientePotterDB(ajustes, HttpFalso())  # type: ignore[arg-type]

    assert cliente_potterdb.buscar("Harry", None, 5) == []
    assert len(intentos) == 2


def test_el_cliente_real_traduce_un_404_en_ausencia() -> None:
    from app.core.config import Ajustes
    from app.servicios.importacion import ClientePotterDB

    class Respuesta:
        status_code = 404

        def json(self) -> dict[str, Any]:
            return {}

    class HttpFalso:
        def get(self, url: str, params: dict[str, Any] | None, headers: dict[str, str]) -> Respuesta:
            return Respuesta()

    cliente_potterdb = ClientePotterDB(Ajustes(), HttpFalso())  # type: ignore[arg-type]

    assert cliente_potterdb.detalle("nadie") is None
