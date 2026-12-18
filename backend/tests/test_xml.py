"""Base XML nativa a través de la API (doble en memoria)."""

from __future__ import annotations

from collections.abc import Callable

from fastapi.testclient import TestClient

NS = "https://anuario.hogwarts/schema/v1"

EDITORIAL = {
    "biografia": ["Harry Potter es el único hijo de James y Lily.", "Creció en Privet Drive."],
    "citas": ["No son nuestras habilidades las que muestran lo que somos."],
    "curiosidades": ["Es el buscador más joven de Gryffindor en un siglo."],
    "etiquetas": ["elegido", "gryffindor"],
}


def test_el_alta_crea_la_ficha_editorial_vacia(
    cliente: TestClient, crear_personaje: Callable[..., dict]
) -> None:
    crear_personaje(
        nombre="Albus Dumbledore",
        casa="Gryffindor",
        rol="Director",
        varita={"madera": "sauco", "nucleo": "pluma de fénix", "longitudCm": 38.0},
    )

    respuesta = cliente.get("/api/v1/xml/characters/albus-dumbledore")

    assert respuesta.status_code == 200
    assert "application/xml" in respuesta.headers["content-type"]
    assert respuesta.headers["etag"]
    assert "<identidad><nombre>Albus Dumbledore</nombre></identidad>" in respuesta.text
    assert "<editorial>" in respuesta.text
    assert 'casa="Gryffindor"' in respuesta.text
    # Los hechos no se copian al XML: la varita se queda en PostgreSQL.
    assert "sauco" not in respuesta.text


def test_listado_xml_por_casa(
    cliente: TestClient, crear_personaje: Callable[..., dict]
) -> None:
    crear_personaje(nombre="Harry Potter", casa="Gryffindor")
    crear_personaje(nombre="Draco Malfoy", casa="Slytherin")

    gryffindor = cliente.get("/api/v1/xml/characters", params={"casa": "Gryffindor"})

    assert gryffindor.status_code == 200
    assert "harry-potter" in gryffindor.text
    assert "draco-malfoy" not in gryffindor.text


def test_documento_inexistente(cliente: TestClient) -> None:
    respuesta = cliente.get("/api/v1/xml/characters/nadie")

    assert respuesta.status_code == 404
    assert respuesta.json()["codigo"] == "NO_ENCONTRADO"


def test_editar_la_ficha_editorial_la_persiste(
    cliente: TestClient, cabeceras_admin: dict[str, str], crear_personaje: Callable[..., dict]
) -> None:
    crear_personaje(nombre="Severus Snape", rol="Profesor de Pociones")

    respuesta = cliente.put(
        "/api/v1/xml/characters/severus-snape",
        json=EDITORIAL,
        headers=cabeceras_admin,
    )

    assert respuesta.status_code == 200
    assert respuesta.headers["etag"]
    assert "<parrafo>Harry Potter es el único hijo de James y Lily.</parrafo>" in respuesta.text
    assert "<etiqueta>elegido</etiqueta>" in respuesta.text
    assert 'usuario="admin@test.local"' in respuesta.text

    guardado = cliente.get("/api/v1/xml/characters/severus-snape")
    assert "<cita>No son nuestras habilidades las que muestran lo que somos.</cita>" in guardado.text


def test_un_etag_antiguo_devuelve_conflicto(
    cliente: TestClient, cabeceras_admin: dict[str, str], crear_personaje: Callable[..., dict]
) -> None:
    crear_personaje(nombre="Minerva McGonagall")

    respuesta = cliente.put(
        "/api/v1/xml/characters/minerva-mcgonagall",
        json=EDITORIAL,
        headers={**cabeceras_admin, "If-Match": '"huella-vieja"'},
    )

    assert respuesta.status_code == 409
    assert respuesta.json()["codigo"] == "CONFLICTO_EDICION"


def test_el_etag_actual_permite_guardar(
    cliente: TestClient, cabeceras_admin: dict[str, str], crear_personaje: Callable[..., dict]
) -> None:
    crear_personaje(nombre="Rubeus Hagrid")
    actual = cliente.get("/api/v1/xml/characters/rubeus-hagrid").headers["etag"]

    respuesta = cliente.put(
        "/api/v1/xml/characters/rubeus-hagrid",
        json=EDITORIAL,
        headers={**cabeceras_admin, "If-Match": actual},
    )

    assert respuesta.status_code == 200


def test_el_reindexado_fusiona_identidad_y_conserva_la_biografia(
    cliente: TestClient, cabeceras_admin: dict[str, str], crear_personaje: Callable[..., dict]
) -> None:
    personaje = crear_personaje(nombre="Horace Slughorn", rol="Profesor")
    cliente.put("/api/v1/xml/characters/horace-slughorn", json=EDITORIAL, headers=cabeceras_admin)
    cliente.patch(
        f"/api/v1/characters/{personaje['id']}",
        json={"rol": "Director", "nombre": "Horace E. F. Slughorn"},
        headers=cabeceras_admin,
    )

    respuesta = cliente.post("/api/v1/xml/reindexar", json={}, headers=cabeceras_admin)

    assert respuesta.status_code == 200
    assert respuesta.json()["documentos"] == 1
    documento = cliente.get("/api/v1/xml/characters/horace-slughorn").text
    assert 'rol="Director"' in documento
    assert "<nombre>Horace E. F. Slughorn</nombre>" in documento
    # La parte editorial no se reconstruye al fusionar la identidad.
    assert "Creció en Privet Drive." in documento


def test_validar_un_documento_correcto(
    cliente: TestClient, cabeceras_admin: dict[str, str]
) -> None:
    xml = (
        f'<personaje xmlns="{NS}" slug="dobby" casa="Sin casa" rol="">'
        "<identidad><nombre>Dobby</nombre></identidad><editorial/></personaje>"
    )

    respuesta = cliente.post("/api/v1/xml/validar", json={"xml": xml}, headers=cabeceras_admin)

    assert respuesta.status_code == 200
    assert respuesta.json()["valido"] is True


def test_validar_rechaza_hechos_en_el_xml(
    cliente: TestClient, cabeceras_admin: dict[str, str]
) -> None:
    xml = (
        f'<personaje xmlns="{NS}" slug="dobby" casa="Sin casa">'
        "<nombre>Dobby</nombre><varita madera=\"sauco\"/></personaje>"
    )

    respuesta = cliente.post("/api/v1/xml/validar", json={"xml": xml}, headers=cabeceras_admin)

    assert respuesta.status_code == 422
    assert respuesta.json()["codigo"] == "XML_INVALIDO"


def test_el_auror_no_edita_ni_reindexa(
    cliente: TestClient, cabeceras_auror: dict[str, str], crear_personaje: Callable[..., dict]
) -> None:
    crear_personaje(nombre="Pomona Sprout")

    edicion = cliente.put(
        "/api/v1/xml/characters/pomona-sprout", json=EDITORIAL, headers=cabeceras_auror
    )
    reindexado = cliente.post("/api/v1/xml/reindexar", json={}, headers=cabeceras_auror)

    assert edicion.status_code == 403
    assert reindexado.status_code == 403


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
