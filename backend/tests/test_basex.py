"""Cliente de BaseX con ``httpx.MockTransport``: sin servidor XML real."""

from __future__ import annotations

from collections.abc import Callable
from pathlib import Path

import httpx
import pytest
from app.core.config import Ajustes
from app.core.errors import ApiError
from app.repos.basex import BaseXRest

Peticiones = list[httpx.Request]


def _ajustes() -> Ajustes:
    return Ajustes(basex_url="http://basex.test", basex_coleccion="anuario")


def _cliente(handler: Callable[[httpx.Request], httpx.Response]) -> tuple[BaseXRest, Peticiones]:
    peticiones: Peticiones = []

    def registrar(peticion: httpx.Request) -> httpx.Response:
        peticiones.append(peticion)
        return handler(peticion)

    transporte = httpx.MockTransport(registrar)
    return BaseXRest(_ajustes(), httpx.Client(transport=transporte)), peticiones


def test_disponible_consulta_la_raiz_rest() -> None:
    cliente, _ = _cliente(lambda peticion: httpx.Response(200, text="anuario"))

    assert cliente.disponible() is True


def test_disponible_es_falso_si_no_hay_conexion() -> None:
    def caida(peticion: httpx.Request) -> httpx.Response:
        raise httpx.ConnectError("sin conexión")

    cliente, _ = _cliente(caida)

    assert cliente.disponible() is False


def test_guardar_hace_put_con_la_ruta_del_documento() -> None:
    def handler(peticion: httpx.Request) -> httpx.Response:
        # La colección ya existe; solo se escribe el documento.
        if peticion.method == "GET":
            return httpx.Response(200, text="")
        return httpx.Response(201)

    cliente, peticiones = _cliente(handler)

    cliente.guardar("dobby", "<personaje/>")

    assert peticiones[0].method == "GET"
    documento = peticiones[1]
    assert documento.method == "PUT"
    assert documento.url.path.endswith("/rest/anuario/personajes/dobby.xml")
    assert documento.read() == b"<personaje/>"
    assert documento.headers["content-type"].startswith("application/xml")


def test_la_primera_escritura_crea_la_coleccion() -> None:
    def handler(peticion: httpx.Request) -> httpx.Response:
        if peticion.method == "GET":
            return httpx.Response(404, text="Database 'anuario' was not found.")
        if peticion.url.path == "/rest/anuario":
            return httpx.Response(201)
        return httpx.Response(201)

    cliente, peticiones = _cliente(handler)

    cliente.guardar("dobby", "<personaje/>")
    cliente.guardar("luna", "<personaje/>")

    assert [p.method for p in peticiones] == ["GET", "PUT", "PUT", "PUT"]
    assert peticiones[1].url.path == "/rest/anuario"
    assert peticiones[2].url.path.endswith("dobby.xml")
    # La colección se comprueba una sola vez por proceso.
    assert peticiones[3].url.path.endswith("luna.xml")


def test_guardar_documento_invalido_responde_xml_invalido() -> None:
    def handler(peticion: httpx.Request) -> httpx.Response:
        if peticion.method == "GET":
            return httpx.Response(200, text="")
        return httpx.Response(400)

    cliente, _ = _cliente(handler)

    with pytest.raises(ApiError) as error:
        cliente.guardar("dobby", "<personaje/>")

    assert error.value.codigo == "XML_INVALIDO"
    assert error.value.estado == 422


def test_obtener_documento_y_404() -> None:
    cliente, _ = _cliente(lambda peticion: httpx.Response(200, text="<personaje/>"))
    assert cliente.obtener("dobby") == "<personaje/>"

    ausente, _ = _cliente(lambda peticion: httpx.Response(404))
    assert ausente.obtener("nadie") is None


def test_obtener_con_error_del_servidor() -> None:
    cliente, _ = _cliente(lambda peticion: httpx.Response(500))

    with pytest.raises(ApiError) as error:
        cliente.obtener("dobby")

    assert error.value.codigo == "BASE_XML_NO_DISPONIBLE"


def test_listar_construye_xquery_con_filtros_escapados() -> None:
    cliente, peticiones = _cliente(lambda peticion: httpx.Response(200, text="<fichas/>"))

    cliente.listar("Gryffindor", "O'Hara")

    # La primera petición asegura la colección; la última es la consulta XQuery.
    consulta = peticiones[-1].read().decode("utf-8")
    assert peticiones[-1].headers["content-type"].startswith("application/xml")
    assert '<query xmlns="http://basex.org/rest">' in consulta
    assert "collection('anuario/personajes')" in consulta
    assert "'Gryffindor'" in consulta
    # La aguja va en minúsculas, sin comodines y con la comilla escapada.
    assert "o''hara" in consulta
    assert "translate(" in consulta


def test_modificar_rol_ejecuta_la_actualizacion_y_devuelve_el_documento() -> None:
    def handler(peticion: httpx.Request) -> httpx.Response:
        if peticion.method == "POST":
            return httpx.Response(200, text="")
        return httpx.Response(200, text="<personaje><rol>Director</rol></personaje>")

    cliente, peticiones = _cliente(handler)

    documento = cliente.modificar_rol("albus-dumbledore", "Director")

    consulta = peticiones[0].read().decode("utf-8")
    assert "replace value of node" in consulta
    assert "<rol>Director</rol>" in documento


def test_consulta_con_error_devuelve_503() -> None:
    cliente, _ = _cliente(lambda peticion: httpx.Response(500))

    with pytest.raises(ApiError) as error:
        cliente.consulta("count(collection('anuario/personajes'))")

    assert error.value.codigo == "BASE_XML_NO_DISPONIBLE"


def test_conexion_perdida_al_consultar() -> None:
    def caida(peticion: httpx.Request) -> httpx.Response:
        raise httpx.ReadTimeout("tarde")

    cliente, _ = _cliente(caida)

    with pytest.raises(ApiError) as error:
        cliente.listar(None, None)

    assert error.value.estado == 503


def test_el_doble_en_memoria_cubre_las_mismas_operaciones() -> None:
    from app.repos.basex import XmlMemoria

    almacen = XmlMemoria()
    almacen.guardar(
        "dobby",
        '<personaje xmlns="https://anuario.hogwarts/schema/v1" slug="dobby">'
        "<nombre>Dobby</nombre><casa>SinCasa</casa></personaje>",
    )

    assert almacen.disponible() is True
    assert almacen.obtener("dobby") is not None
    assert "dobby" in almacen.listar(None, None)
    assert almacen.listar("Gryffindor", None) == "<fichas/>"
    assert "Director" in almacen.modificar_rol("dobby", "Director")
    with pytest.raises(ApiError):
        almacen.modificar_rol("nadie", "Director")
    with pytest.raises(ApiError):
        almacen.consulta("count(.)")


def test_el_xsd_del_repositorio_valida(tmp_path: Path) -> None:
    from lxml import etree

    esquema = etree.XMLSchema(etree.parse(str(Path(__file__).resolve().parents[1] / "xsd" / "anuario.xsd")))

    assert esquema is not None
    assert tmp_path.exists()
