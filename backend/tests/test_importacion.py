"""Relleno puntual de PotterDB con un cliente falso: sin red en las pruebas."""

from __future__ import annotations

from typing import Any
from uuid import uuid4

import httpx
from app.core.errors import ApiError
from fastapi.testclient import TestClient


def registro(
    slug: str,
    nombre: str,
    casa: str | None = "Gryffindor",
    **atributos: Any,
) -> dict[str, Any]:
    return {
        "id": str(uuid4()),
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
        imagen: bytes | None = None,
        fallo_imagen: bool = False,
    ) -> None:
        self._detalle = detalle
        self._busqueda = busqueda or []
        self._imagen = imagen
        self._fallo_imagen = fallo_imagen
        self.descargas: list[str] = []

    def detalle(self, slug: str) -> dict[str, Any] | None:
        return self._detalle

    def buscar(self, texto: str | None, casa: str | None, maximo: int) -> list[dict[str, Any]]:
        return self._busqueda[:maximo]

    def descargar(self, url: str) -> tuple[bytes, str]:
        """Como el cliente real: apunta lo pedido y falla si la prueba lo pide."""
        self.descargas.append(url)
        if self._fallo_imagen or self._imagen is None:
            raise ApiError("IMPORTACION_ERROR", "El CDN de PotterDB no responde.", 502)
        return self._imagen, "image/png"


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


# --- Retrato descargado de PotterDB -----------------------------------------


def _resumen(cliente: TestClient, indice: int = 0) -> dict[str, Any]:
    return cliente.get("/api/v1/characters").json()["elementos"][indice]


def test_la_importacion_guarda_el_retrato_en_nuestro_formato(
    cliente: TestClient, cabeceras_admin: dict[str, str], app, png: bytes
) -> None:
    ficha = registro("harry-potter", "Harry Potter", image="https://cdn.potterdb.com/harry.png")
    falso = ClienteFalso(detalle=ficha, imagen=png)
    app.state.contenedor.servicio_importacion._cliente = falso

    respuesta = _importar(cliente, cabeceras_admin, slug="harry-potter")

    assert respuesta.status_code == 200
    assert falso.descargas == ["https://cdn.potterdb.com/harry.png"]
    referencia = _resumen(cliente)["retrato"]
    assert referencia and referencia.startswith("/media/")
    sha = referencia.rsplit("/", 1)[1]
    binario = cliente.get(f"/api/v1/media/{sha}")
    assert binario.status_code == 200
    assert binario.headers["content-type"] == "image/jpeg"
    assert cliente.get(f"/api/v1/media/{sha}/miniatura").status_code == 200


def test_un_retrato_ya_guardado_no_se_pisa(
    cliente: TestClient, cabeceras_admin: dict[str, str], app, png: bytes
) -> None:
    ficha = registro("luna-lovegood", "Luna Lovegood", image="https://cdn.potterdb.com/luna.png")
    falso = ClienteFalso(detalle=ficha, imagen=png)
    app.state.contenedor.servicio_importacion._cliente = falso

    _importar(cliente, cabeceras_admin, slug="luna-lovegood")
    primero = _resumen(cliente)["retrato"]

    _importar(cliente, cabeceras_admin, slug="luna-lovegood", forzarOrigen=True)

    assert len(falso.descargas) == 1
    assert _resumen(cliente)["retrato"] == primero


def test_si_la_descarga_falla_la_ficha_se_importa_igual(
    cliente: TestClient, cabeceras_admin: dict[str, str], app
) -> None:
    ficha = registro(
        "draco-malfoy", "Draco Malfoy", "Slytherin", image="https://cdn.potterdb.com/draco.png"
    )
    app.state.contenedor.servicio_importacion._cliente = ClienteFalso(
        detalle=ficha, fallo_imagen=True
    )

    respuesta = _importar(cliente, cabeceras_admin, slug="draco-malfoy")

    assert respuesta.status_code == 200
    assert respuesta.json()["importados"] == 1
    assert _resumen(cliente)["retrato"] is None


def test_las_imagenes_se_pueden_desactivar(
    cliente: TestClient, cabeceras_admin: dict[str, str], app, png: bytes
) -> None:
    app.state.contenedor.ajustes.potterdb_imagenes = False
    ficha = registro("ginny-weasley", "Ginny Weasley", image="https://cdn.potterdb.com/ginny.png")
    falso = ClienteFalso(detalle=ficha, imagen=png)
    app.state.contenedor.servicio_importacion._cliente = falso

    _importar(cliente, cabeceras_admin, slug="ginny-weasley")

    assert falso.descargas == []
    assert _resumen(cliente)["retrato"] is None


def test_el_cliente_real_descarga_la_imagen() -> None:
    from app.core.config import Ajustes
    from app.servicios.importacion import ClientePotterDB

    def manejador(peticion: httpx.Request) -> httpx.Response:
        assert peticion.url == "https://cdn.potterdb.com/harry.png"
        # El CDN de Fandom responde 403 a quien no manda el Referer del wiki.
        if not peticion.headers.get("referer"):
            return httpx.Response(403)
        assert peticion.headers["referer"] == "https://harrypotter.fandom.com/"
        return httpx.Response(200, headers={"content-type": "image/png"}, content=b"PNG")

    transporte = httpx.MockTransport(manejador)
    cliente_potterdb = ClientePotterDB(Ajustes(), httpx.Client(transport=transporte))

    assert cliente_potterdb.descargar("https://cdn.potterdb.com/harry.png") == (b"PNG", "image/png")


def test_el_cliente_real_solo_acepta_enlaces_https() -> None:
    import pytest
    from app.core.config import Ajustes
    from app.servicios.importacion import ClientePotterDB

    cliente_potterdb = ClientePotterDB(Ajustes())

    with pytest.raises(ApiError) as error:
        cliente_potterdb.descargar("http://cdn.potterdb.com/harry.png")
    assert error.value.estado == 502


def test_el_cliente_real_corta_una_imagen_demasiado_grande() -> None:
    import pytest
    from app.core.config import Ajustes
    from app.servicios.importacion import ClientePotterDB

    def manejador(peticion: httpx.Request) -> httpx.Response:
        return httpx.Response(200, content=b"x" * 32)

    transporte = httpx.MockTransport(manejador)
    cliente_potterdb = ClientePotterDB(
        Ajustes(imagen_max_bytes=16), httpx.Client(transport=transporte)
    )

    with pytest.raises(ApiError) as error:
        cliente_potterdb.descargar("https://cdn.potterdb.com/grande.png")
    assert error.value.estado == 413


def test_el_cliente_real_avisa_si_el_retrato_da_404() -> None:
    import pytest
    from app.core.config import Ajustes
    from app.servicios.importacion import ClientePotterDB

    def manejador(peticion: httpx.Request) -> httpx.Response:
        return httpx.Response(404)

    transporte = httpx.MockTransport(manejador)
    cliente_potterdb = ClientePotterDB(Ajustes(), httpx.Client(transport=transporte))

    with pytest.raises(ApiError) as error:
        cliente_potterdb.descargar("https://cdn.potterdb.com/nada.png")
    assert error.value.estado == 502
