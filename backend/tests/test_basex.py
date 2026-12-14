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
DOC = (
    '<personaje xmlns="https://anuario.hogwarts/schema/v1" slug="dobby" casa="Sin casa" rol="">'
    "<identidad><nombre>Dobby</nombre></identidad>"
    "<editorial><biografia><parrafo>Elfo libre.</parrafo></biografia></editorial>"
    "</personaje>"
)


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


def test_crear_si_falta_escribe_el_documento() -> None:
    def handler(peticion: httpx.Request) -> httpx.Response:
        if peticion.method == "GET":
            return httpx.Response(404, text="no existe")
        return httpx.Response(201)

    cliente, peticiones = _cliente(handler)

    assert cliente.crear_si_falta("dobby", DOC) is True

    assert peticiones[0].method == "GET"
    documento = peticiones[-1]
    assert documento.method == "PUT"
    assert documento.url.path.endswith("/rest/anuario/personajes/dobby.xml")
    assert documento.read() == DOC.encode("utf-8")
    assert documento.headers["content-type"].startswith("application/xml")


def test_un_listado_de_la_base_cuenta_como_documento_ausente() -> None:
    """BaseX devuelve 200 con ``<database/>`` cuando la ruta no existe."""

    def handler(peticion: httpx.Request) -> httpx.Response:
        if peticion.url.path == "/rest/anuario":
            return httpx.Response(200, text='<database xmlns="http://basex.org/rest" name="anuario"/>')
        if peticion.method == "GET":
            return httpx.Response(200, text='<database name="anuario"/>')
        return httpx.Response(201)

    cliente, peticiones = _cliente(handler)

    assert cliente.crear_si_falta("dobby", DOC) is True
    assert peticiones[-1].method == "PUT"
    assert cliente.obtener("dobby") is None


def test_crear_si_falta_no_pisa_un_documento_existente() -> None:
    cliente, peticiones = _cliente(lambda peticion: httpx.Response(200, text=DOC))

    assert cliente.crear_si_falta("dobby", "<otro/>") is False
    assert all(peticion.method == "GET" for peticion in peticiones)


def test_la_primera_escritura_crea_la_coleccion() -> None:
    def handler(peticion: httpx.Request) -> httpx.Response:
        if peticion.url.path == "/rest/anuario" and peticion.method == "GET":
            return httpx.Response(404, text="Database 'anuario' was not found.")
        if peticion.url.path == "/rest/anuario" and peticion.method == "PUT":
            return httpx.Response(201)
        if peticion.url.path.endswith(".xml") and peticion.method == "GET":
            return httpx.Response(404)
        return httpx.Response(201)

    cliente, peticiones = _cliente(handler)

    cliente.crear_si_falta("dobby", DOC)
    cliente.crear_si_falta("luna", DOC)

    rutas = [peticion.url.path for peticion in peticiones]
    assert rutas[0] == "/rest/anuario"
    # La colección se comprueba una sola vez por proceso (GET + PUT de creación).
    assert rutas.count("/rest/anuario") == 2


def test_documento_rechazado_responde_xml_invalido() -> None:
    def handler(peticion: httpx.Request) -> httpx.Response:
        if peticion.url.path == "/rest/anuario":
            return httpx.Response(200)
        if peticion.method == "GET":
            return httpx.Response(404)
        return httpx.Response(400)

    cliente, _ = _cliente(handler)

    with pytest.raises(ApiError) as error:
        cliente.crear_si_falta("dobby", "<personaje/>")

    assert error.value.codigo == "XML_INVALIDO"
    assert error.value.estado == 422


def test_obtener_documento_y_404() -> None:
    cliente, _ = _cliente(lambda peticion: httpx.Response(200, text=DOC))
    assert cliente.obtener("dobby") == DOC

    ausente, _ = _cliente(lambda peticion: httpx.Response(404))
    assert ausente.obtener("nadie") is None


def test_obtener_con_error_del_servidor() -> None:
    cliente, _ = _cliente(lambda peticion: httpx.Response(500))

    with pytest.raises(ApiError) as error:
        cliente.obtener("dobby")

    assert error.value.codigo == "BASE_XML_NO_DISPONIBLE"


def test_listar_filtra_por_el_atributo_casa_de_la_identidad() -> None:
    cliente, peticiones = _cliente(lambda peticion: httpx.Response(200, text="<fichas/>"))

    cliente.listar("Gryffindor", "O'Hara")

    consulta = peticiones[-1].read().decode("utf-8")
    assert peticiones[-1].headers["content-type"].startswith("application/xml")
    assert '<query xmlns="http://basex.org/rest">' in consulta
    assert "collection('anuario/personajes')" in consulta
    assert "'Gryffindor'" in consulta
    # La aguja va en minúsculas, sin comodines y con la comilla escapada.
    assert "o''hara" in consulta
    assert "translate(" in consulta


def test_fusionar_identidad_solo_toca_la_identidad() -> None:
    cliente, peticiones = _cliente(lambda peticion: httpx.Response(200, text=""))

    cliente.fusionar_identidad("albus-dumbledore", "Albus Dumbledore", "Gryffindor", "Director")

    consulta = peticiones[0].read().decode("utf-8")
    assert "replace value of node" in consulta
    assert "@casa" in consulta
    assert "@rol" in consulta
    assert "identidad" in consulta
    # Nunca se reemplaza el bloque editorial al fusionar la identidad.
    assert "editorial" not in consulta


def test_guardar_editorial_reemplaza_el_nodo_con_parse_xml() -> None:
    cliente, peticiones = _cliente(lambda peticion: httpx.Response(200, text=""))

    cliente.guardar_editorial("dobby", "<editorial><citas><cita>Libre.</cita></citas></editorial>")

    consulta = peticiones[0].read().decode("utf-8")
    assert "parse-xml" in consulta
    assert "replace node" in consulta
    assert "Libre." in consulta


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

    assert almacen.crear_si_falta("dobby", DOC) is True
    assert almacen.crear_si_falta("dobby", DOC) is False
    assert almacen.disponible() is True
    assert almacen.obtener("dobby") is not None
    assert "dobby" in almacen.listar(None, None)
    assert almacen.listar("Gryffindor", None) == "<fichas/>"

    almacen.fusionar_identidad("dobby", "Dobby Libre", "Gryffindor", "Duende")
    fusionado = almacen.obtener("dobby") or ""
    assert 'casa="Gryffindor"' in fusionado
    assert "<nombre>Dobby Libre</nombre>" in fusionado
    assert "Elfo libre." in fusionado

    almacen.guardar_editorial(
        "dobby", "<editorial><citas><cita>Libre.</cita></citas></editorial>"
    )
    assert "Libre." in (almacen.obtener("dobby") or "")
    with pytest.raises(ApiError):
        almacen.fusionar_identidad("nadie", "Nadie", "Sin casa", "")
    with pytest.raises(ApiError):
        almacen.consulta("count(.)")


def test_el_xsd_del_repositorio_valida(tmp_path: Path) -> None:
    from lxml import etree

    esquema = etree.XMLSchema(
        etree.parse(str(Path(__file__).resolve().parents[1] / "xsd" / "anuario.xsd"))
    )

    assert esquema is not None
    assert tmp_path.exists()
